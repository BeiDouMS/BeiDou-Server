package org.gms.server.maps;

import org.gms.client.inventory.Pet;
import org.gms.service.CharacterDataStore.SaveTransaction;
import org.gms.service.HexaMatrixService;
import org.gms.util.DatabaseConnection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mockStatic;

/** 角色、宠物与两份 HEXA 数据走真实 MyBatis 和短连接，仅替换独立连接的来源。 */
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_DATADIR", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PASSWORD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
class PetHexaSaveScratchMysqlTest {
    private static final int CID = 37199;

    @Test @Timeout(45)
    void oneCharacterTransactionRetriesFailuresAndAcknowledgesOnlyItsOwnSnapshot() throws Exception {
        var source = MapleMapNetworkCombatTest.scratchDataSource();
        String schema = "bd_pet_hexa_" + UUID.randomUUID().toString().replace("-", "");
        try (var control = source.getConnection(); var ddl = control.createStatement()) {
            MapleMapNetworkCombatTest.verifyInstance(control);
            ddl.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
            try (AutoCloseable cleanup = () -> ddl.execute("DROP DATABASE " + schema);
                 var db = MapleMapNetworkCombatTest.inCatalog(source, schema);
                 var observer = source.getConnection();
                 var connections = mockStatic(DatabaseConnection.class)) {
                MapleMapNetworkCombatTest.verifyInstance(observer);
                assertEquals(schema, observer.getCatalog());
                setup(db);
                connections.when(DatabaseConnection::getConnection).thenAnswer(ignored -> source.getConnection());
                var active = Pet.loadFromDb(5000000, (short) 1, 101);
                var other = Pet.loadFromDb(5000000, (short) 2, 100);
                var stale = Pet.loadFromDb(5000000, (short) 1, 101);
                assertNotNull(active);
                assertNotNull(other);
                assertNotNull(stale);
                List<Pet> pets = List.of(active, other, active);
                assertThrows(SQLException.class, () -> Pet.saveToDb(db, pets));
                assertThrows(SQLException.class, () -> HexaMatrixService.saveToDb(db, CID));
                try (var tx = new SaveTransaction(db)) {
                    assertThrows(SQLException.class, () -> Pet.saveToDb(db, List.of(active, stale)));
                }

                HexaMatrixService.load(CID);
                mutate(pets, 1);
                connections.clearInvocations();
                // 事务内已经更新，另一连接仍只能看到旧存档。提前返回，模拟后续步骤失败。
                try (var tx = new SaveTransaction(db)) {
                    stage(db, pets, 1);
                    verify(db, 1);
                    verify(observer, 0);
                }
                verify(observer, 0);
                HexaMatrixService.clearCache(CID);
                assertEquals(2, HexaMatrixService.getSkills(CID).getFirst().getSkillLevel());

                // 模拟技能已写而属性写失败。异常须交还角色事务，不能吞掉后部分提交。
                try (var sql = db.createStatement()) {
                    sql.execute("RENAME TABLE hexastats TO unavailable_stats");
                    try (var tx = new SaveTransaction(db)) {
                        assertThrows(SQLException.class, () -> stage(db, pets, 1));
                    } finally {
                        sql.execute("RENAME TABLE unavailable_stats TO hexastats");
                    }
                }
                verify(observer, 0);
                HexaMatrixService.clearCache(CID);
                Runnable first;
                try (var tx = new SaveTransaction(db)) {
                    first = stage(db, pets, 1);
                    // 玩家在写完 SQL 到收到提交回执之间修改了同一批对象。
                    mutate(pets, 2);
                    tx.commit();
                    first.run();
                }
                verify(observer, 1);
                HexaMatrixService.clearCache(CID);
                try (var tx = new SaveTransaction(db)) {
                    var second = stage(db, pets, 2);
                    first.run();
                    tx.commit();
                    second.run();
                }
                verify(observer, 2);
                // 干净快照不应再次写表，也不能由主存档另开连接。
                try (var sql = db.createStatement()) {
                    sql.execute("RENAME TABLE pets TO unavailable_pets, hexastats TO unavailable_stats");
                    try (var tx = new SaveTransaction(db)) {
                        var savedPets = Pet.saveToDb(db, pets);
                        var savedHexa = HexaMatrixService.saveToDb(db, CID);
                        tx.commit();
                        savedPets.run();
                        savedHexa.run();
                    } finally {
                        sql.execute("RENAME TABLE unavailable_pets TO pets, unavailable_stats TO hexastats");
                    }
                }
                connections.verifyNoInteractions();

                // 另一份旧副本不能静默覆盖已提交的新宠物状态。
                stale.setTameness(200);
                try (var tx = new SaveTransaction(db)) {
                    assertThrows(SQLException.class, () -> Pet.saveToDb(db, List.of(stale)));
                }
                verify(observer, 2);
                standaloneActions(active, observer);
            } finally {
                HexaMatrixService.clearCache(CID);
            }
        }
    }

    private static void standaloneActions(Pet active, Connection observer) throws SQLException {
        var old = HexaMatrixService.getSkills(CID);
        HexaMatrixService.clearCache(CID);
        var fresh = HexaMatrixService.getSkills(CID);
        assertNotSame(old, fresh);
        assertEquals(3, fresh.getFirst().getSkillLevel());
        active.setTameness(88);
        active.saveToDb();
        assertEquals(HexaMatrixService.CODE_OK, HexaMatrixService.setStat(CID, 50000000, 33, 44, 55));
        assertEquals(HexaMatrixService.CODE_OK, HexaMatrixService.activate(CID, 10000001));
        assertEquals(HexaMatrixService.CODE_INVALID_STATE, HexaMatrixService.activate(CID, 10000001));
        try (var sql = observer.createStatement(); var rows = sql.executeQuery("""
                SELECT p.closeness, s.slv, a.stat0, a.stat1, a.stat2 FROM pets p
                JOIN hexaskills s ON s.charid=37199 AND s.skillid=1241500
                JOIN hexastats a ON a.charid=s.charid WHERE p.petid=101
                """)) {
            assertTrue(rows.next());
            assertEquals(88, rows.getInt(1));
            assertEquals(30, rows.getInt(2));
            assertEquals(33, rows.getInt(3));
            assertEquals(44, rows.getInt(4));
            assertEquals(55, rows.getInt(5));
            assertFalse(rows.next());
        }
    }

    private static void setup(Connection db) throws SQLException {
        var migration = new ResourceDatabasePopulator();
        migration.setCommentPrefixes("--", "#");
        for (var file : List.of("V1.0.6__create_characters", "V1.0.29__create_pets", "V1.11.38__hexa")) {
            migration.addScript(new ClassPathResource("db/migration/" + file + ".sql"));
        }
        migration.populate(db);
        try (var sql = db.createStatement()) {
            sql.executeUpdate("INSERT INTO characters(id,accountid,name,level) VALUES(37199,911,'Save',20)");
            sql.executeUpdate("""
                    INSERT INTO pets(petid,name,level,closeness,fullness,summoned)
                    VALUES(100,'Other',1,3,100,0),(101,'Active',1,5,100,1)
                    """);
            sql.executeUpdate("INSERT INTO hexaskills(charid,skillid,slv) VALUES(37199,1141500,1)");
            sql.executeUpdate("INSERT INTO hexastats(charid,`index`,coreid,stat0) VALUES(37199,0,50000000,10)");
        }
    }

    private static void mutate(List<Pet> pets, int n) {
        pets.getFirst().setTameness(5 + n);
        pets.get(1).setFullness(100 - n);
        HexaMatrixService.getSkills(CID).getFirst().setSkillLevel(1 + n);
        HexaMatrixService.getStats(CID).get(0).setStat(0, 10 + n, n);
    }

    private static Runnable stage(Connection db, List<Pet> pets, int n) throws SQLException {
        try (var update = db.prepareStatement("UPDATE characters SET level=? WHERE id=?")) {
            update.setInt(1, 20 + n);
            update.setInt(2, CID);
            assertEquals(1, update.executeUpdate());
        }
        var savedPets = Pet.saveToDb(db, pets);
        var savedHexa = HexaMatrixService.saveToDb(db, CID);
        return () -> {
            savedPets.run();
            savedHexa.run();
        };
    }

    private static void verify(Connection con, int n) throws SQLException {
        try (var sql = con.createStatement(); var rows = sql.executeQuery("""
                SELECT c.level, p.closeness, q.fullness, s.slv, a.stat0, a.level0 FROM characters c
                JOIN pets p ON p.petid=101 JOIN pets q ON q.petid=100
                JOIN hexaskills s ON s.charid=c.id JOIN hexastats a ON a.charid=c.id
                WHERE c.id=37199 AND s.skillid=1141500 AND a.coreid=50000000
                """)) {
            assertTrue(rows.next());
            assertEquals(20 + n, rows.getInt(1));
            assertEquals(5 + n, rows.getInt(2));
            assertEquals(100 - n, rows.getInt(3));
            assertEquals(1 + n, rows.getInt(4));
            assertEquals(10 + n, rows.getInt(5));
            assertEquals(n, rows.getInt(6));
            assertFalse(rows.next());
        }
    }
}
