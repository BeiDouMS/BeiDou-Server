package org.gms.server.expeditions;

import com.alibaba.druid.pool.DruidDataSource;
import org.gms.server.expeditions.ExpeditionBossAuditStore.AuditRow;
import org.gms.service.persistence.ExpeditionBossAuditDataService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.gms.server.expeditions.ExpeditionBossAuditRetryTest.sample;
import static org.junit.jupiter.api.Assertions.*;

/** Invoke-Test 隔离的无业务数据 MySQL。先后在两个 JVM 设置 STAGE=write/replay，复用同一个临时目录。 */
@EnabledIfEnvironmentVariable(named = "MAPLE083_TEST_ROOT", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_AUDIT_SCRATCH_PORT", matches = "[1-9][0-9]{4}")
@EnabledIfEnvironmentVariable(named = "BD_AUDIT_SCRATCH_STAGE", matches = "write|replay")
class ExpeditionBossAuditScratchMysqlTest {
    @Test void outageLostReplyAndConcurrentRecovery() throws Exception {
        Path root = Path.of(System.getenv("MAPLE083_TEST_ROOT")).toRealPath();
        Path data = root.resolve("audit-mysql").toRealPath();
        assertTrue(data.startsWith(root));
        int port = Integer.parseInt(System.getenv("BD_AUDIT_SCRATCH_PORT"));
        assertTrue(port > 33060 && port <= 65535);
        String url = "jdbc:mysql://127.0.0.1:" + port + "/";
        String options = "?connectTimeout=3000&socketTimeout=8000&useSSL=false&allowPublicKeyRetrieval=true";
        boolean first = "write".equals(System.getenv("BD_AUDIT_SCRATCH_STAGE"));
        try (var control = DriverManager.getConnection(url + options, "root", "");
             var admin = control.createStatement()) {
            try (var rs = admin.executeQuery("SELECT @@datadir,@@port,@@bind_address,VERSION()")) {
                assertTrue(rs.next());
                assertTrue(Files.isSameFile(data, Path.of(rs.getString(1))));
                assertEquals(port, rs.getInt(2));
                assertEquals("127.0.0.1", rs.getString(3));
                assertTrue(rs.getString(4).startsWith("8."));
            }
            if (first) {
                admin.execute("CREATE DATABASE bd_scratch_ebk");
                admin.execute("USE bd_scratch_ebk");
                try (var ddl = getClass().getResourceAsStream(
                        "/db/migration/V1.11.47__create_expedition_boss_kill_log.sql")) {
                    assertNotNull(ddl);
                    admin.execute(new String(ddl.readAllBytes(), StandardCharsets.UTF_8));
                }
            }
        }
        try (var pool = new DruidDataSource()) {
            pool.setUrl(url + "bd_scratch_ebk" + options);
            pool.setUsername("root");
            pool.setPassword("");
            pool.setMaxActive(8);
            pool.setDefaultAutoCommit(first);
            Path pending = ExpeditionBossAuditRetry.destination(root.resolve("audit-pending"), pool.getUrl());
            assertNotNull(pending);
            if (first) {
                var failures = new ExpeditionBossAuditRetry(pending, row -> {
                    if (row.channelId() == 1) {
                        try (var con = pool.getConnection()) {
                            con.close();
                            return ExpeditionBossAuditStore.writeOnce(ExpeditionBossAuditDataService.using(con), row);
                        } catch (SQLException disconnected) {
                            throw new IllegalStateException(disconnected);
                        }
                    }
                    assertTrue(write(pool, row));
                    throw new IllegalStateException("lost acknowledgement");
                });
                assertThrows(IllegalStateException.class, () -> failures.save(sample(1)));
                assertThrows(IllegalStateException.class, () -> failures.save(sample(2)));
                assertEquals(2, pendingCount(pending));
                assertEquals(1, count(pool));
                return;
            }
            assertEquals(2, pendingCount(pending));
            var worker = new ExpeditionBossAuditRetry(pending, row -> write(pool, row));
            worker.replay(Long.MAX_VALUE);
            worker.replay(Long.MAX_VALUE);
            assertEquals(0, pendingCount(pending));
            assertEquals(2, count(pool));
            assertFalse(worker.save(sample(1)));
            try (var threads = Executors.newFixedThreadPool(6)) {
                var writes = new ArrayList<Future<Boolean>>();
                for (int i = 0; i < 12; i++) writes.add(threads.submit(() -> write(pool, sample(3))));
                int inserted = 0;
                for (var write : writes) if (write.get()) inserted++;
                assertEquals(1, inserted);
            }
            try (var con = pool.getConnection(); var sql = con.createStatement()) {
                try (var rs = sql.executeQuery("SELECT IS_FREE_LOCK('s9.ebk:0:3:8810018:1798200085')")) {
                    assertTrue(rs.next());
                    assertEquals(1, rs.getInt(1));
                }
                try (var rs = sql.executeQuery("SELECT GET_LOCK('s9.ebk:0:4:8810018:1798200085', 0)")) {
                    assertTrue(rs.next());
                    assertEquals(1, rs.getInt(1));
                }
                try {
                    assertThrows(IllegalStateException.class, () -> worker.save(sample(4)));
                    assertEquals(1, pendingCount(pending));
                } finally {
                    sql.execute("SELECT RELEASE_LOCK('s9.ebk:0:4:8810018:1798200085')");
                }
            }
            worker.replay(Long.MAX_VALUE);
            assertEquals(4, count(pool));
            assertEquals(0, pendingCount(pending));
        }
    }

    private long pendingCount(Path pending) throws Exception {
        try (var files = Files.list(pending)) {
            return files.count();
        }
    }

    private boolean write(DruidDataSource pool, AuditRow row) {
        try (Connection con = pool.getConnection()) {
            return ExpeditionBossAuditStore.writeOnce(ExpeditionBossAuditDataService.using(con), row);
        } catch (SQLException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private int count(DruidDataSource pool) throws SQLException {
        try (var con = pool.getConnection(); var sql = con.createStatement();
             var rs = sql.executeQuery("SELECT id, start_at, kill_at, duration_ms, total_damage, damage_detail "
                     + "FROM expedition_boss_kill_log")) {
            int rows = 0;
            while (rs.next()) {
                assertTrue(rs.getLong(1) > 0);
                assertEquals(1798200000000L, rs.getTimestamp(2).getTime());
                assertEquals(1798200085000L, rs.getTimestamp(3).getTime());
                assertEquals(84124L, rs.getLong(4));
                assertEquals(9381000111L, rs.getLong(5));
                assertEquals(sample(1).damageDetailJson(), rs.getString(6));
                rows++;
            }
            return rows;
        }
    }
}
