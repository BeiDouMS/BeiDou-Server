package org.gms.server.maps;

import org.flywaydb.core.Flyway;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.entity.CharacterSaveRows.Area;
import org.gms.dao.mapper.CharacterSaveMapper;
import org.gms.service.CharacterDataStore.SaveTransaction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 默认目录与显式迁移目录分别验收，所有写入局限于通过隔离门禁的随机测试库。 */
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_DATADIR", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PASSWORD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
class TransactionalEngineScratchMysqlTest {
    private static final String OPTIONAL = "db/optional/transactional-engine";
    private static final String SCRIPT = OPTIONAL + "/V1.12.115__transactional_engines.sql";
    private static final Set<String> ORIGINAL = Set.of("area_info", "drop_data", "makercreatedata",
            "makerrecipedata", "makerrewarddata", "makerreagentdata", "newyear", "nxcoupons");

    /** 给仅初始化存档子集的测试复用，不回放其他迁移，不接管业务事务。 */
    static void migrateAndCheckArea(Connection db) throws Exception {
        MapleMapNetworkCombatTest.verifyInstance(db);
        assertTrue(db.getAutoCommit());
        assertTrue(db.getCatalog().matches("bd_[a-z0-9_]+_[0-9a-f]{32}"));
        long expiry = number(db, "SELECT @@SESSION.information_schema_stats_expiry");
        ScriptUtils.executeSqlScript(db, new ClassPathResource(SCRIPT));
        assertEquals(expiry, number(db, "SELECT @@SESSION.information_schema_stats_expiry"));
        assertEquals("InnoDB", engine(db, "area_info"));
    }

    @Test @Timeout(240)
    void optionalFlywayUpgradePreservesRowsAndRestoresDmlRollback() throws Exception {
        var ds = MapleMapNetworkCombatTest.scratchDataSource();
        String schema = "bd_engine_" + token();
        try (var control = ds.getConnection(); var sql = control.createStatement()) {
            MapleMapNetworkCombatTest.verifyInstance(control);
            sql.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
            try (AutoCloseable cleanup = () -> sql.execute("DROP DATABASE " + schema);
                 var db = MapleMapNetworkCombatTest.inCatalog(ds, schema)) {
                var defaults = Flyway.configure().dataSource(ds).validateOnMigrate(false).outOfOrder(true).load();
                int count = defaults.migrate().migrationsExecuted;
                assertTrue(count > 0);
                assertEquals(0, applied(db));
                var before = nonTransactional(db);
                assertEquals(ORIGINAL, before);
                int id = seed(db);
                long drops = number(db, "SELECT COUNT(*) FROM drop_data");
                assertTrue(drops > 0);

                var maintenance = Flyway.configure().dataSource(ds).validateOnMigrate(false).outOfOrder(true)
                        .locations("classpath:db/migration", "classpath:" + OPTIONAL).load();
                assertEquals(1, maintenance.migrate().migrationsExecuted);
                assertEquals(1, applied(db));
                assertEquals(0, maintenance.migrate().migrationsExecuted);
                migrateAndCheckArea(db);
                var after = nonTransactional(db);
                assertEquals(Set.of(), after);
                assertEquals(drops, number(db, "SELECT COUNT(*) FROM drop_data"));
                assertEquals(1, number(db, """
                        SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema=DATABASE()
                        AND table_name='area_info' AND index_name='idx_bd_area_info_owner'
                        AND seq_in_index=1 AND column_name='charid'
                        """));
                verifyRollback(db, id);
                System.out.println("ENGINE083 default=" + count + " before=" + before + " after=" + after
                        + " optional=1 replay=0 drops=" + drops + " rollback=ok");
            }
        }
    }

    private static int seed(Connection db) throws SQLException {
        try (var sql = db.createStatement()) {
            sql.executeUpdate("INSERT INTO characters(accountid,name,level) VALUES(1,'TxArea',18)");
            int id = Math.toIntExact(number(db, "SELECT id FROM characters WHERE name='TxArea'"));
            try (var insert = db.prepareStatement("INSERT INTO area_info(id,charid,area,info) VALUES(7,?,9,'before')")) {
                insert.setInt(1, id);
                assertEquals(1, insert.executeUpdate());
            }
            // 先把较小的自增值放进元数据缓存，再推进真实游标并删除大编号。
            // 只剩 id=7 时仍须保留 90001，不能从 MAX(id)+1 或旧统计恢复。
            long expiry = number(db, "SELECT @@SESSION.information_schema_stats_expiry");
            try {
                sql.execute("SET SESSION information_schema_stats_expiry=86400");
                String cursor = """
                        SELECT AUTO_INCREMENT FROM information_schema.tables
                        WHERE table_schema=DATABASE() AND table_name='area_info'
                        """;
                assertTrue(number(db, cursor) < 90000);
                try (var insert = db.prepareStatement(
                        "INSERT INTO area_info(id,charid,area,info) VALUES(90000,?,10,'historical')")) {
                    insert.setInt(1, id);
                    assertEquals(1, insert.executeUpdate());
                }
                assertEquals(1, sql.executeUpdate("DELETE FROM area_info WHERE id=90000"));
                assertEquals(7, number(db, "SELECT MAX(id) FROM area_info"));
                sql.execute("SET SESSION information_schema_stats_expiry=0");
                assertTrue(number(db, cursor) >= 90001);
            } finally {
                sql.execute("SET SESSION information_schema_stats_expiry=" + expiry);
            }
            return id;
        }
    }

    private static void verifyRollback(Connection db, int id) throws SQLException {
        // 和真实角色保存一样，先写主表，再经正式 Mapper 删旧、插新；模拟后置步骤失败。
        try (var tx = new SaveTransaction(db);
             var update = db.prepareStatement("UPDATE characters SET level=19 WHERE id=?")) {
            update.setInt(1, id);
            assertEquals(1, update.executeUpdate());
            BorrowedMapper.call(db, CharacterSaveMapper.class, mapper -> {
                assertEquals(1, mapper.deleteAreas(id));
                assertEquals(1, mapper.insertAreas(id, List.of(new Area(9, "attempt"))));
                return null;
            });
            assertEquals(19, number(db, "SELECT level FROM characters WHERE name='TxArea'"));
            assertTrue(number(db, "SELECT id FROM area_info WHERE info='attempt'") >= 90001);
        }
        assertTrue(db.getAutoCommit());
        assertEquals(18, number(db, "SELECT level FROM characters WHERE name='TxArea'"));
        assertEquals(7, number(db, "SELECT id FROM area_info WHERE area=9 AND info='before'"));
        assertEquals(0, number(db, "SELECT COUNT(*) FROM area_info WHERE info='attempt'"));
    }

    @Test @Timeout(45)
    void resumeOnPartialSchemaSkipsViewsUnlistedNamesAndAdjacentDatabase() throws Exception {
        var ds = MapleMapNetworkCombatTest.scratchDataSource();
        var neighbor = MapleMapNetworkCombatTest.scratchDataSource();
        String schema = "bd_partial_" + token();
        String other = "bd_neighbor_" + token();
        try (var control = ds.getConnection(); var admin = control.createStatement()) {
            MapleMapNetworkCombatTest.verifyInstance(control);
            admin.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
            try (AutoCloseable cleanup = () -> admin.execute("DROP DATABASE " + schema);
                 var db = MapleMapNetworkCombatTest.inCatalog(ds, schema);
                 var sql = db.createStatement()) {
                admin.execute("CREATE DATABASE " + other + " CHARACTER SET utf8mb4");
                try (AutoCloseable cleanupOther = () -> admin.execute("DROP DATABASE " + other);
                     var adjacent = MapleMapNetworkCombatTest.inCatalog(neighbor, other)) {
                    var area = new ClassPathResource("db/migration/V1.0.2__create_area_info.sql");
                    ScriptUtils.executeSqlScript(db, area);
                    ScriptUtils.executeSqlScript(adjacent, area);
                    // 模拟中断时第一张表已转换，另有偏离默认引擎的旧表、同前缀业务外表和视图。
                    sql.execute("ALTER TABLE area_info ENGINE=InnoDB");
                    sql.execute("""
                            CREATE TABLE pq_config (
                                id INT NOT NULL PRIMARY KEY COMMENT '临时测试配置编号'
                            ) ENGINE=MEMORY COMMENT='隔离测试历史默认引擎表'
                            """);
                    sql.executeUpdate("INSERT INTO pq_config(id) VALUES(17)");
                    sql.execute("""
                            CREATE TABLE area_info_backup (
                                id INT NOT NULL PRIMARY KEY COMMENT '临时测试备份编号'
                            ) ENGINE=MyISAM COMMENT='隔离测试白名单外表'
                            """);
                    sql.execute("CREATE VIEW makercreatedata AS SELECT id FROM pq_config");
                    // 使用非默认值，防止脚本误把当前连接的过期时间恢复成固定常量。
                    sql.execute("SET SESSION information_schema_stats_expiry=7321");
                    migrateAndCheckArea(db);
                    migrateAndCheckArea(db);
                    assertEquals("InnoDB", engine(db, "pq_config"));
                    assertEquals(17, number(db, "SELECT id FROM makercreatedata"));
                    assertEquals("MyISAM", engine(db, "area_info_backup"));
                    assertEquals("MyISAM", engine(adjacent, "area_info"));
                    assertEquals(0, number(db, """
                            SELECT COUNT(*) FROM information_schema.tables
                            WHERE table_schema=DATABASE() AND table_name='drop_data'
                            """));
                }
            }
        }
    }

    private static String token() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private static String engine(Connection db, String table) throws SQLException {
        try (var sql = db.prepareStatement("""
                SELECT ENGINE FROM information_schema.tables WHERE table_schema=DATABASE()
                AND table_type='BASE TABLE' AND table_name=?
                """)) {
            sql.setString(1, table);
            try (var rows = sql.executeQuery()) {
                assertTrue(rows.next());
                String engine = rows.getString(1);
                assertFalse(rows.next());
                return engine;
            }
        }
    }

    private static Set<String> nonTransactional(Connection db) throws SQLException {
        var found = new TreeSet<String>();
        try (var sql = db.createStatement(); var rows = sql.executeQuery("""
                SELECT t.table_name FROM information_schema.tables t
                JOIN information_schema.engines e ON e.engine=t.engine
                WHERE t.table_schema=DATABASE() AND t.table_type='BASE TABLE' AND e.transactions='NO'
                """)) {
            while (rows.next()) found.add(rows.getString(1));
        }
        return found;
    }

    private static long applied(Connection db) throws SQLException {
        return number(db, """
                SELECT COUNT(*) FROM flyway_schema_history WHERE version='1.12.115'
                AND script='V1.12.115__transactional_engines.sql' AND success=1
                """);
    }

    private static long number(Connection db, String query) throws SQLException {
        try (var sql = db.createStatement(); var rows = sql.executeQuery(query)) {
            assertTrue(rows.next());
            long result = rows.getLong(1);
            assertFalse(rows.wasNull());
            assertFalse(rows.next());
            return result;
        }
    }
}
