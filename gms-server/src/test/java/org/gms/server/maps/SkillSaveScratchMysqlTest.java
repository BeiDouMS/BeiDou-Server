package org.gms.server.maps;

import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.gms.dao.entity.CharacterSaveRows.Skill;
import org.gms.service.CharacterDataStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Phaser;
import java.util.concurrent.TimeUnit;

import static org.gms.constants.skills.ILArchMage.BIG_BANG;
import static org.gms.constants.skills.ILArchMage.CHAIN_LIGHTNING;
import static org.junit.jupiter.api.Assertions.*;

/** 不同角色同时保存相同技能。每条连接沿用真实角色事务，测试自身不重试死锁。 */
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_DATADIR", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PASSWORD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
class SkillSaveScratchMysqlTest {
    private static final int FIRST = 98, PLAYERS = 12, ROUNDS = 10;

    @Test @Timeout(45)
    void interleavedSkillPairsKeepTheirIdsAndRollbackWithCharacter() throws Exception {
        var source = MapleMapNetworkCombatTest.scratchDataSource();
        String schema = "bd_skills_" + UUID.randomUUID().toString().replace("-", "");
        try (var control = source.getConnection(); var sql = control.createStatement()) {
            MapleMapNetworkCombatTest.verifyInstance(control);
            sql.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
            try (AutoCloseable cleanup = () -> sql.execute("DROP DATABASE " + schema);
                 var db = MapleMapNetworkCombatTest.inCatalog(source, schema)) {
                setup(db);
                for (int id = FIRST; id < FIRST + PLAYERS; id++) {
                    // 同时覆盖创角 INSERT 和正常存档补充缺失技能。
                    var initial = skills(id, 0);
                    CharacterDataStore.skills(db, id, initial.subList(0, 1), true);
                    CharacterDataStore.skills(db, id, initial, false);
                }
                var originalIds = verify(db, 0);

                // 关闭 CLIENT_FOUND_ROWS，使重复保存相同内容时驱动确实允许返回 0。
                source.setUrl(source.getUrl() + "&useAffectedRows=true");
                concurrentSaves(source, schema);
                assertEquals(originalIds, verify(db, ROUNDS));

                // 在角色存档后续步骤失败时，技能不能提前独立提交。
                try (var rollback = new CharacterDataStore.SaveTransaction(db)) {
                    for (int id = FIRST; id < FIRST + PLAYERS; id++) {
                        CharacterDataStore.skills(db, id, skills(id, ROUNDS + 1).reversed(), false);
                    }
                    assertFalse(db.getAutoCommit());
                    assertEquals(originalIds, verify(db, ROUNDS + 1));
                }
                assertTrue(db.getAutoCommit());
                assertEquals(originalIds, verify(db, ROUNDS));
                // 确认 V1.0.49 的外键实际生效，并且只影响对应角色。
                try (var remove = db.prepareStatement("DELETE FROM characters WHERE id=?")) {
                    remove.setInt(1, FIRST);
                    assertEquals(1, remove.executeUpdate());
                }
                try (var check = db.createStatement(); var rows = check.executeQuery(
                        "SELECT COUNT(*),MIN(characterid) FROM skills")) {
                    assertTrue(rows.next());
                    assertEquals(2 * (PLAYERS - 1), rows.getInt(1));
                    assertEquals(FIRST + 1, rows.getInt(2));
                }
            }
        }
    }

    private static void setup(Connection db) throws SQLException {
        // 执行真实的整份外键迁移，包括其依赖的三个关联表。
        var ddl = new ResourceDatabasePopulator();
        ddl.setCommentPrefixes("--", "#");
        for (String script : List.of("V1.0.6__create_characters", "V1.0.9__create_dueyi",
                "V1.0.11__create_famelog", "V1.0.12__create_family", "V1.0.43__create_skill",
                "V1.0.49__some_alter")) {
            ddl.addScript(new ClassPathResource("db/migration/" + script + ".sql"));
        }
        ddl.populate(db);
        try (var insert = db.prepareStatement("INSERT INTO characters(id,accountid,name) VALUES(?,?,?)")) {
            for (int id = FIRST; id < FIRST + PLAYERS; id++) {
                insert.setInt(1, id);
                insert.setInt(2, id);
                insert.setString(3, "skill" + id);
                insert.addBatch();
            }
            insert.executeBatch();
        }
    }

    private static void concurrentSaves(UnpooledDataSource source, String schema) throws Exception {
        var start = new Phaser(PLAYERS);
        var jobs = new ArrayList<Callable<Void>>();
        for (int n = 0; n < PLAYERS; n++) {
            int id = FIRST + n;
            jobs.add(() -> {
                try (var con = source.getConnection()) {
                    assertEquals(schema, con.getCatalog());
                    MapleMapNetworkCombatTest.verifyInstance(con);
                    try (var update = con.prepareStatement("UPDATE characters SET level=? WHERE id=?")) {
                        update.setInt(2, id);
                        for (int round = 1; round <= ROUNDS; round++) {
                            // 仅在上一轮已提交后同步，避免测试屏障本身制造数据库锁等待。
                            if (start.awaitAdvanceInterruptibly(start.arrive(), 8, TimeUnit.SECONDS) < 0) break;
                            var rows = skills(id, round);
                            if (((id + round) & 1) != 0) rows = rows.reversed();
                            try (var tx = new CharacterDataStore.SaveTransaction(con)) {
                                update.setInt(1, 100 + round);
                                assertEquals(1, update.executeUpdate());
                                CharacterDataStore.skills(con, id, rows, false);
                                CharacterDataStore.skills(con, id, rows.reversed(), false);
                                tx.commit();
                            }
                        }
                    }
                } catch (Exception | AssertionError failure) {
                    start.forceTermination();
                    throw failure;
                }
                return null;
            });
        }
        try (var workers = Executors.newFixedThreadPool(PLAYERS)) {
            for (var result : workers.invokeAll(jobs, 30, TimeUnit.SECONDS)) result.get();
        }
    }

    private static List<Skill> skills(int id, int round) {
        return List.of(new Skill(BIG_BANG, round + 1, id - FIRST + 15, -1),
                new Skill(CHAIN_LIGHTNING, id - FIRST + 1, 20 + round, 5_000_000_000L + id * 100L + round));
    }

    private static List<Integer> verify(Connection db, int round) throws SQLException {
        var ids = new ArrayList<Integer>();
        try (var sql = db.createStatement(); var rows = sql.executeQuery("""
                SELECT id, characterid, skillid, skilllevel, masterlevel, expiration
                FROM skills ORDER BY characterid, skillid
                """)) {
            for (int id = FIRST; id < FIRST + PLAYERS; id++) {
                for (var expected : skills(id, round)) {
                    assertTrue(rows.next());
                    assertTrue(rows.getInt(1) > 0);
                    ids.add(rows.getInt(1));
                    assertEquals(id, rows.getInt(2));
                    assertEquals(expected, new Skill(rows.getInt(3), rows.getInt(4), rows.getInt(5), rows.getLong(6)));
                }
            }
            assertFalse(rows.next());
        }
        return ids;
    }
}
