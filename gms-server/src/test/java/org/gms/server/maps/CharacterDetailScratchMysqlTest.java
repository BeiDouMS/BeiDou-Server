package org.gms.server.maps;

import org.gms.dao.entity.CharacterSaveRows;
import org.gms.reincarnation.ReincarnationSkills;
import org.gms.service.CharacterDataStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 通过主键与子行回读验证增量省写，只连接经过目录、地址和端口核验的临时实例。 */
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_DATADIR", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PASSWORD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
class CharacterDetailScratchMysqlTest {
    private static final int ID = 31;
    private final CharacterDataStore.Checkpoint checkpoint = new CharacterDataStore.Checkpoint();
    private final Map<Integer, String> progress = new HashMap<>(Map.of(100, "010"));
    private final List<Integer> maps = new ArrayList<>(List.of(100000000));
    private String area = "1";
    private List<CharacterSaveRows.Event> events = List.of(new CharacterSaveRows.Event("test", 4));
    private List<CharacterSaveRows.Macro> macros = List.of(new CharacterSaveRows.Macro(100, 0, 0, "first", 0, 2));
    private List<CharacterSaveRows.Skill> skills = List.of(new CharacterSaveRows.Skill(100, 2, 3, -1));

    @Test void compareCommittedContentsAndKeepQuestLinksThroughRollbackAndRetry() throws Exception {
        var source = MapleMapNetworkCombatTest.scratchDataSource();
        String schema = "bd_detail_" + UUID.randomUUID().toString().replace("-", "");
        try (var control = source.getConnection(); var sql = control.createStatement()) {
            MapleMapNetworkCombatTest.verifyInstance(control);
            sql.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
            try (AutoCloseable cleanup = () -> sql.execute("DROP DATABASE " + schema);
                 var db = MapleMapNetworkCombatTest.inCatalog(source, schema)) {
                assertEquals(schema, db.getCatalog());
                var ddl = new ResourceDatabasePopulator();
                for (var file : List.of("V1.0.2__create_area_info", "V1.0.5__create_buddies", "V1.0.10__create_eventstats",
                        "V1.0.19__create_keymap", "V1.0.22__create_medalmaps", "V1.0.33__create_quest",
                        "V1.0.39__create_savedlocations", "V1.0.43__create_skill", "V1.0.46__create_trocklocations")) {
                    ddl.addScript(new ClassPathResource("db/migration/" + file + ".sql"));
                }
                ddl.populate(db);
                check(db);
            }
        }
    }

    private void check(Connection db) throws SQLException {
        save(db, true, true);
        int first = number(db, "SELECT queststatusid FROM queststatus");
        int macroId = number(db, "SELECT id FROM skillmacros");
        int locationId = number(db, "SELECT id FROM savedlocations");
        assertTrue(first > 0);
        assertEquals(new CharacterDataStore.SaveStats(1, 0, 9, 0), checkpoint.stats());
        save(db, true, true);
        assertEquals(new CharacterDataStore.SaveStats(1, 1, 10, 8), checkpoint.stats());
        assertEquals(first, number(db, "SELECT queststatusid FROM queststatus"));
        assertEquals(macroId, number(db, "SELECT id FROM skillmacros"));

        var before = checkpoint.stats();
        progress.put(100, "011");
        macros = List.of();
        area = "2";
        save(db, true, false);
        assertEquals(before, checkpoint.stats());
        assertEquals(first, number(db, "SELECT queststatusid FROM queststatus"));
        assertEquals(10, number(db, "SELECT progress FROM questprogress"));
        assertEquals(macroId, number(db, "SELECT id FROM skillmacros"));

        // 即使区域表仍为 MyISAM，回滚后内存恢复旧值也不应沿用旧快照跳过修复。
        area = "1";
        save(db, true, true);
        assertEquals(1, number(db, "SELECT info FROM area_info"));
        int changed = number(db, "SELECT queststatusid FROM queststatus");
        assertNotEquals(first, changed);
        assertEquals(11, number(db, "SELECT progress FROM questprogress JOIN queststatus USING(queststatusid)"));
        assertEquals(0, number(db, "SELECT COUNT(*) FROM skillmacros"));
        assertEquals(locationId, number(db, "SELECT id FROM savedlocations"));

        maps.add(200000000);
        events = null;
        save(db, true, true);
        assertNotEquals(changed, number(db, "SELECT queststatusid FROM queststatus"));
        assertEquals(2, number(db, "SELECT COUNT(*) FROM medalmaps JOIN queststatus USING(queststatusid)"));
        assertEquals(4, number(db, "SELECT info FROM eventstats"));
        events = List.of();
        save(db, true, true);
        assertEquals(0, number(db, "SELECT COUNT(*) FROM eventstats"));

        // 技能即刻删除后重学相同等级，并检验轮回技能独立删除的特殊路径。
        try (var delete = db.createStatement()) {
            assertEquals(1, delete.executeUpdate("DELETE FROM skills WHERE skillid = 100"));
            checkpoint.invalidateSkills();
            save(db, true, true);
            assertEquals(2, number(db, "SELECT skilllevel FROM skills WHERE skillid = 100"));
            skills = List.of(skills.getFirst(), new CharacterSaveRows.Skill(ReincarnationSkills.SKILL, 1, 1, -1));
            save(db, true, true);
            assertEquals(1, delete.executeUpdate("DELETE FROM skills WHERE skillid = 1021"));
            save(db, true, true);
            assertEquals(2, number(db, "SELECT COUNT(*) FROM skills"));
        }
        save(db, false, true);
        assertNotEquals(locationId, number(db, "SELECT id FROM savedlocations"));
        assertEquals(2, checkpoint.stats().full());
    }

    private void save(Connection db, boolean incremental, boolean commit) throws SQLException {
        try (var tx = new CharacterDataStore.SaveTransaction(db)) {
            var detail = tx.details(checkpoint, ID, incremental);
            detail.actions(List.of(new CharacterSaveRows.Key(41, 1, 100)), macros);
            detail.skills(skills);
            var quest = new CharacterSaveRows.Quest(9, 1, 0, 0, 0, 0, progress, maps);
            detail.details(List.of(new CharacterSaveRows.Location("FREE_MARKET", 100000000, 0)),
                    List.of(new CharacterSaveRows.Rock(200000000, 0)),
                    List.of(new CharacterSaveRows.Buddy(11, "test")), List.of(new CharacterSaveRows.Area(4, area)),
                    events, List.of(quest));
            if (commit) tx.commit();
        }
    }

    private static int number(Connection db, String sql) throws SQLException {
        try (var statement = db.createStatement(); var result = statement.executeQuery(sql)) {
            assertTrue(result.next(), sql);
            int number = result.getInt(1);
            assertFalse(result.wasNull());
            assertFalse(result.next());
            return number;
        }
    }
}
