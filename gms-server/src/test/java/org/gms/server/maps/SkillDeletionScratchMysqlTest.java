package org.gms.server.maps;

import org.gms.dao.entity.CharacterSaveRows.Skill;
import org.gms.service.CharacterDataStore;
import org.gms.service.CharacterDataStore.SaveTransaction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

/** 以独立连接复现旧快照、技能回收与同等级重学交错，只使用随机临时库。 */
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_DATADIR", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PASSWORD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
class SkillDeletionScratchMysqlTest {
    private static final int ID = 73;
    private static final int SKILL = 100;
    private final CharacterDataStore.Checkpoint checkpoint = new CharacterDataStore.Checkpoint();
    private final CharacterDataStore.SkillWrites writes = new CharacterDataStore.SkillWrites();
    private final AtomicReference<List<Skill>> memory = new AtomicReference<>(grant(1));

    @Test @Timeout(55)
    void revokeCannotBeUndoneByAnOlderSnapshot() throws Exception {
        var source = MapleMapNetworkCombatTest.scratchDataSource();
        String schema = "bd_revoke_" + UUID.randomUUID().toString().replace("-", "");
        try (var control = source.getConnection(); var sql = control.createStatement()) {
            MapleMapNetworkCombatTest.verifyInstance(control);
            sql.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
            try (AutoCloseable cleanup = () -> sql.execute("DROP DATABASE " + schema);
                 var db = MapleMapNetworkCombatTest.inCatalog(source, schema);
                 var separate = source.getConnection()) {
                assertEquals(schema, separate.getCatalog());
                MapleMapNetworkCombatTest.verifyInstance(separate);
                var ddl = new ResourceDatabasePopulator();
                ddl.setCommentPrefixes("--", "#");
                for (var file : List.of("V1.0.6__create_characters", "V1.0.9__create_dueyi", "V1.0.11__create_famelog",
                        "V1.0.12__create_family", "V1.0.2__create_area_info", "V1.0.5__create_buddies", "V1.0.10__create_eventstats",
                        "V1.0.19__create_keymap", "V1.0.22__create_medalmaps", "V1.0.33__create_quest",
                        "V1.0.39__create_savedlocations", "V1.0.43__create_skill", "V1.0.46__create_trocklocations",
                        "V1.0.49__some_alter")) {
                    ddl.addScript(new ClassPathResource("db/migration/" + file + ".sql"));
                }
                ddl.populate(db);
                try (var insert = db.prepareStatement("INSERT INTO characters(id,accountid,name) VALUES(?,?,?)")) {
                    insert.setInt(1, ID);
                    insert.setInt(2, ID);
                    insert.setString(3, "revoke" + ID);
                    assertEquals(1, insert.executeUpdate());
                }
                save(db, true);
                assertEquals(1, level(db));
                racingDelete(db, separate);
                retryDeletion(db, separate);
                relearn(db, separate);
            }
        }
    }

    private void racingDelete(Connection db, Connection separate) throws Exception {
        memory.set(grant(2));
        var captured = new CountDownLatch(1);
        var write = new CountDownLatch(1);
        var deleting = new CountDownLatch(1);
        var removed = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var saving = workers.submit(() -> {
                try (var tx = new SaveTransaction(db)) {
                    stage(db, tx, () -> {
                        var snapshot = memory.get();
                        captured.countDown();
                        await(write);
                        return snapshot;
                    });
                    // 独立删除可在提交前摘掉内存行，SQL 会等待前一事务结束。
                    await(removed);
                    tx.commit();
                }
                return true;
            });
            try {
                assertTrue(captured.await(10, SECONDS));
                var deletion = workers.submit(() -> {
                    deleting.countDown();
                    var action = remove();
                    removed.countDown();
                    writes.flush(separate, ID, action, () -> false);
                    return true;
                });
                assertTrue(deleting.await(5, SECONDS));
                assertFalse(removed.await(120, MILLISECONDS));
                write.countDown();
                assertTrue(saving.get(15, SECONDS));
                assertTrue(deletion.get(15, SECONDS));
            } finally {
                write.countDown();
                removed.countDown();
            }
        }
        save(db, true);
        assertEquals(0, level(db));
    }

    private void retryDeletion(Connection db, Connection separate) throws SQLException {
        memory.set(grant(3));
        save(db, true);
        var action = remove();
        // 连接不处于独立提交模式时拒绝删除，标记留给下一次正常存档。
        separate.setAutoCommit(false);
        try {
            assertThrows(SQLException.class, () -> writes.flush(separate, ID, action, () -> false));
        } finally {
            separate.rollback();
            separate.setAutoCommit(true);
        }
        save(db, false);
        assertEquals(3, level(db));
        save(db, true);
        assertEquals(0, level(db));
        memory.set(grant(3));
        save(db, true);
        writes.flush(separate, ID, action, () -> false);
        assertEquals(3, level(db));
    }

    private void relearn(Connection db, Connection separate) throws SQLException {
        try (var tx = new SaveTransaction(db)) {
            var details = tx.details(checkpoint, ID, true);
            details.actions(List.of(), List.of());
            var action = remove();
            writes.flush(separate, ID, action, () -> false);
            memory.set(grant(3));
            // 开始存档后才发生删除，重学前后的技能内容和前一轮完全相同。
            tx.skills(writes, ID, memory::get, false);
            details.details(List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
            tx.commit();
        }
        assertEquals(3, level(db));
        var stale = remove();
        memory.set(grant(3));
        writes.flush(separate, ID, stale, () -> !memory.get().isEmpty());
        assertEquals(3, level(db));
        var first = remove();
        memory.set(grant(4));
        var second = remove();
        writes.flush(separate, ID, first, () -> false);
        assertEquals(3, level(db));
        writes.flush(separate, ID, second, () -> false);
        assertEquals(0, level(db));
    }

    private CharacterDataStore.SkillWrites.Removal remove() {
        return writes.remove(SKILL, () -> {
            memory.set(List.of());
            checkpoint.invalidateSkills();
            return true;
        });
    }

    private static List<Skill> grant(int level) {
        return List.of(new Skill(SKILL, level, 5, -1));
    }

    private void save(Connection db, boolean commit) throws SQLException {
        try (var tx = new SaveTransaction(db)) {
            stage(db, tx, memory::get);
            if (commit) tx.commit();
        }
    }

    private void stage(Connection db, SaveTransaction tx, Supplier<List<Skill>> source) throws SQLException {
        // 与全量存档相同，先锁定并更新父行，再写有外键约束的技能明细。
        try (var update = db.prepareStatement("UPDATE characters SET level=level+1 WHERE id=?")) {
            update.setInt(1, ID);
            assertEquals(1, update.executeUpdate());
        }
        var details = tx.details(checkpoint, ID, true);
        details.actions(List.of(), List.of());
        tx.skills(writes, ID, source, false);
        details.details(List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
    }

    private static int level(Connection db) throws SQLException {
        try (var sql = db.prepareStatement("SELECT skilllevel FROM skills WHERE characterid = ? AND skillid = ?")) {
            sql.setInt(1, ID);
            sql.setInt(2, SKILL);
            try (var rows = sql.executeQuery()) {
                if (!rows.next()) return 0;
                int level = rows.getInt(1);
                assertTrue(level > 0);
                assertFalse(rows.next());
                return level;
            }
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(10, SECONDS));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        }
    }
}
