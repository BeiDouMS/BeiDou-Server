package org.gms.server.maps;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.sql.Connection;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 对最终 classpath 上的真实 Flyway 链验收，禁止连接业务库。 */
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_DATADIR", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PASSWORD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
class StandaloneMigrationScratchMysqlTest {
    @Test void emptyDatabaseUpgradeAndReplayKeepCharacterLimit() throws Exception {
        var ds = MapleMapNetworkCombatTest.scratchDataSource();
        String schema = "bd_deploy_" + UUID.randomUUID().toString().replace("-", "");
        try (var root = ds.getConnection(); var sql = root.createStatement()) {
            MapleMapNetworkCombatTest.verifyInstance(root);
            sql.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
            try (AutoCloseable cleanup = () -> sql.execute("DROP DATABASE " + schema);
                 var con = MapleMapNetworkCombatTest.inCatalog(ds, schema)) {
                var migration = Flyway.configure().dataSource(ds).outOfOrder(true).validateOnMigrate(false).load();
                int applied = migration.migrate().migrationsExecuted;
                assertTrue(applied > 0);
                assertEquals(1, number(con, "SELECT COUNT(*) FROM flyway_schema_history "
                        + "WHERE version='1.12.113' AND success=1 AND script='V1.12.113__character_limit_break.sql'"));
                assertEquals(199999, number(con, "SELECT column_default FROM information_schema.columns "
                        + "WHERE table_schema=DATABASE() AND table_name='characters' AND column_name='limitBreak' "
                        + "AND data_type='bigint' AND is_nullable='NO'"));
                try (var insert = con.createStatement()) {
                    insert.executeUpdate("INSERT INTO characters (accountid,name) VALUES (1,'deploycheck')");
                    assertEquals(199999, number(con, "SELECT limitBreak FROM characters WHERE name='deploycheck'"));
                    insert.executeUpdate("UPDATE characters SET limitBreak=5000000001 WHERE name='deploycheck'");
                }
                ScriptUtils.executeSqlScript(con, new ClassPathResource("db/migration/V1.12.113__character_limit_break.sql"));
                assertEquals(0, migration.migrate().migrationsExecuted);
                assertEquals(5000000001L, number(con, "SELECT limitBreak FROM characters WHERE name='deploycheck'"));
                System.out.println("SCHEMA083 migrated=" + applied + " replay=0 v113=ok");
            }
        }
    }

    private static long number(Connection con, String query) throws Exception {
        try (var statement = con.createStatement(); var result = statement.executeQuery(query)) {
            assertTrue(result.next());
            long value = result.getLong(1);
            assertFalse(result.wasNull());
            assertFalse(result.next());
            return value;
        }
    }
}
