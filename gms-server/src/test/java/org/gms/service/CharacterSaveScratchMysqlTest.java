package org.gms.service;

import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.entity.CharacterSaveData;
import org.gms.dao.entity.CharacterSaveRows;
import org.gms.dao.entity.ItemStoreRow;
import org.gms.dao.mapper.CharacterSaveMapper;
import org.gms.dao.mapper.ItemStoreMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** 只使用本机隔离 MySQL 的随机测试库。合成角色和物品验证驱动返回的键、关联及事务边界。 */
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_DATADIR", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PASSWORD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
@org.junit.jupiter.api.extension.ExtendWith(org.gms.support.OfflineGameContext.class)
public class CharacterSaveScratchMysqlTest {
    @Test void parentAndChildBatchesShareCallerTransaction() throws Exception {
        String schema = "bd_save_test_" + UUID.randomUUID().toString().replace("-", "");
        String url = "jdbc:mysql://127.0.0.1:" + System.getenv("BD_SCRATCH_MYSQL_PORT") + "/";
        var ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, "root", System.getenv("BD_SCRATCH_MYSQL_PASSWORD"));
        try (var root = ds.getConnection(); var sql = root.createStatement()) {
            var directory = Path.of(System.getenv("BD_SCRATCH_MYSQL_DATADIR")).toRealPath();
            var temp = Path.of(System.getProperty("java.io.tmpdir")).toRealPath();
            boolean scratch = !directory.equals(temp) && directory.startsWith(temp);
            for (Path part : directory) scratch |= "_xy_test_temp".equalsIgnoreCase(part.toString());
            assertTrue(scratch);
            try (var rows = sql.executeQuery("SELECT @@datadir,@@port,@@bind_address")) {
                assertTrue(rows.next());
                assertTrue(Files.isSameFile(directory, Path.of(rows.getString(1))));
                assertEquals(Integer.parseInt(System.getenv("BD_SCRATCH_MYSQL_PORT")), rows.getInt(2));
                assertEquals("127.0.0.1", rows.getString(3));
            }
            sql.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
            ds.setUrl(url + schema);
            try (var con = ds.getConnection()) {
                setup(con);
                ScriptUtils.executeSqlScript(con, new ClassPathResource("db/migration/V1.12.109__equipment_instance.sql"));
                ScriptUtils.executeSqlScript(con, new ClassPathResource("db/migration/V1.12.118__android_appearance.sql"));
                ScriptUtils.executeSqlScript(con, new ClassPathResource("db/migration/V1.12.119__android_listing_appearance.sql"));
                ScriptUtils.executeSqlScript(con, new ClassPathResource("db/migration/V1.12.110__equipment_listing.sql"));
                verifyConcurrentCooldowns(ds, con);
                verifySnapshots(con);
            } finally {
                sql.execute("DROP DATABASE " + schema);
            }
        }
    }

    private static long deadlocks(Connection con) throws SQLException {
        try (var statement = con.createStatement();
             var row = statement.executeQuery("SELECT COUNT FROM information_schema.innodb_metrics WHERE NAME = 'lock_deadlocks'")) {
            assertTrue(row.next());
            return row.getLong(1);
        }
    }

    // Only called on the verified local scratch database above. Force both
    // disconnects to hold compatible gap locks before either attempts INSERT.
    private static void verifyConcurrentCooldowns(UnpooledDataSource ds, Connection con) throws Exception {
        ScriptUtils.executeSqlScript(con, new ClassPathResource("db/migration/V1.0.7__create_cooldowns.sql"));
        ScriptUtils.executeSqlScript(con, new ClassPathResource("db/migration/V1.0.30__create_playerdiseases.sql"));
        long before = deadlocks(con);
        var ready = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var tasks = List.of(2, 3).stream().map(id -> pool.submit(() -> {
                try (var session = ds.getConnection(); var sql = session.createStatement()) {
                    session.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
                    session.setAutoCommit(false);
                    try {
                        sql.executeUpdate("DELETE FROM cooldowns WHERE charid=" + id);
                        ready.await(10, TimeUnit.SECONDS);
                        CharacterDataStore.effects(session, id,
                                List.of(new CharacterSaveRows.Cooldown(1141500, 1000L + id, 360000L)),
                                List.of(new CharacterSaveRows.Disease(id, 120, 1, 10000)));
                        session.commit();
                    } catch (Exception error) {
                        session.rollback();
                        throw error;
                    }
                }
                return id;
            })).toList();
            for (var task : tasks) task.get(30, TimeUnit.SECONDS);
        }
        assertTrue(deadlocks(con) > before, "The two disconnects must actually contend");
        for (String table : List.of("cooldowns", "playerdiseases")) {
            try (var sql = con.createStatement();
                 var rows = sql.executeQuery("SELECT * FROM " + table + " ORDER BY charid")) {
                for (int id : List.of(2, 3)) {
                    assertTrue(rows.next());
                    assertEquals(id, rows.getInt("charid"));
                    if (table.equals("cooldowns")) {
                        assertEquals(1141500, rows.getInt("SkillID"));
                        assertEquals(1000L + id, rows.getLong("StartTime"));
                        assertEquals(360000L, rows.getLong("length"));
                    } else assertEquals(id, rows.getInt("disease"));
                }
                assertFalse(rows.next());
            }
        }
    }

    public static void setup(Connection con) throws SQLException {
        for (String file : List.of("V1.0.6__create_characters", "V1.0.17__create_inventory",
                "V1.0.22__create_medalmaps", "V1.0.33__create_quest", "V1.11.7__add_inventoryequipment_potential",
                "V1.11.15__add_inventoryequipment_spark_soul_starforce", "V1.11.25__fusion_anvil",
                "V1.11.28__add_bonus_potential3", "V1.11.29__auction", "V1.11.30__add_equip_limitbreak",
                "V1.11.35__nirvana_flame", "V1.11.42__arcane_force_equip_columns")) {
            ScriptUtils.executeSqlScript(con, new ClassPathResource("db/migration/" + file + ".sql"));
        }
        for (String extension : List.of("V1.11.83__enhance_starforce_potential_meta", "V1.11.85__soul_weapon_columns")) {
            var script = new ClassPathResource("db/migration/" + extension + ".sql");
            if (script.exists()) ScriptUtils.executeSqlScript(con, script);
        }
        ScriptUtils.executeSqlScript(con, new ClassPathResource("db/migration/V1.12.111__item_container_version.sql"));
        ScriptUtils.executeSqlScript(con, new ClassPathResource("db/migration/V1.12.113__character_limit_break.sql"));
    }

    private static void verifySnapshots(Connection con) throws SQLException {
        var character = new CharacterSaveData();
        character.setName("fixture");
        character.setAccountId(11);
        character.setSp("1,2");
        character.setLevel(20);
        character.setIntelligence(41);
        character.setDataString("sample");
        character.setLastExpGainTime(new Timestamp(1700000000000L));
        character.setLimitBreak(300000L);
        con.setAutoCommit(false);
        BorrowedMapper.call(con, CharacterSaveMapper.class, mapper -> {
            assertEquals(1, mapper.insertCharacter(character));
            assertTrue(character.getId() > 0);
            assertEquals(1, mapper.updateCharacter(character));
            assertEquals(character.getId(), mapper.characterId("fixture"));
            assertEquals(11, mapper.accountId("fixture"));
            assertEquals("fixture", mapper.characterName(character.getId()));
            return null;
        });
        int id = character.getId();
        var quests = new ArrayList<CharacterSaveRows.Quest>();
        for (int n = 1; n <= 129; n++) {
            quests.add(new CharacterSaveRows.Quest(n, 1, 100, 0, 0, 1, Map.of(n, "002"), List.of(n)));
        }
        BorrowedMapper.call(con, CharacterSaveMapper.class, mapper -> {
            CharacterDataStore.replaceQuests(mapper, id, quests);
            return null;
        });
        var items = new ArrayList<ItemStoreRow>();
        for (int n = 1; n <= 65; n++) {
            var row = new ItemStoreRow();
            row.setInventoryType(n % 2 == 0 ? 2 : 1);
            row.setItemId(1000000 + n);
            row.setQuantity(1);
            row.setPosition(n);
            row.setIntelligence(n);
            row.setLimitBreak(3100000000L + n);
            row.setPetId(-1);
            row.setOwner("");
            row.setGiftFrom("");
            row.setBundles(n);
            items.add(row);
        }
        ItemStoreService.replace(con, 6, false, id, items);
        assertFalse(con.getAutoCommit());
        assertEquals(129, count(con, "SELECT COUNT(*) FROM queststatus s JOIN questprogress p USING(queststatusid) "
                + "JOIN medalmaps m USING(queststatusid) WHERE s.quest = p.progressid AND s.quest = m.mapid"));
        List<ItemStoreRow> loaded = BorrowedMapper.call(con, ItemStoreMapper.class,
                mapper -> mapper.load(6, false, id, null, true));
        assertEquals(65, loaded.size());
        for (var row : loaded) {
            assertEquals(row.getPosition(), row.getBundles());
            assertEquals(1000000 + row.getPosition(), row.getItemId());
            if (row.getInventoryType() == 1) {
                assertEquals(row.getPosition(), row.getIntelligence());
                assertEquals(3100000000L + row.getPosition(), row.getLimitBreak());
            }
        }
        con.rollback();
        assertEquals(0, count(con, "SELECT COUNT(*) FROM characters"));
        assertEquals(0, count(con, "SELECT COUNT(*) FROM queststatus"));
        assertEquals(0, count(con, "SELECT COUNT(*) FROM inventoryitems"));

        con.setAutoCommit(true);
        var storageVersion = new ItemContainerVersion();
        ItemStoreService.replace(con, 2, true, 11, items, storageVersion, null);
        assertTrue(con.getAutoCommit());
        var invalid = items.getFirst();
        invalid.setOwner(null);
        assertThrows(SQLException.class, () -> ItemStoreService.replace(con, 2, true, 11, List.of(invalid), storageVersion, null));
        assertTrue(con.getAutoCommit());
        assertEquals(65, count(con, "SELECT COUNT(*) FROM inventoryitems WHERE type = 2 AND accountid = 11"));
        ItemStoreService.replace(con, 2, true, 11, List.of(), storageVersion, null);
        assertEquals(0, count(con, "SELECT COUNT(*) FROM inventoryequipment"));
    }

    private static int count(Connection con, String query) throws SQLException {
        try (var stmt = con.createStatement(); var rs = stmt.executeQuery(query)) {
            assertTrue(rs.next());
            return rs.getInt(1);
        }
    }
}
