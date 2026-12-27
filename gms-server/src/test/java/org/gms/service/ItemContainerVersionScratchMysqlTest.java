package org.gms.service;

import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.gms.client.inventory.ItemFactory;
import org.gms.dao.entity.ItemStoreRow;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.function.Executable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
class ItemContainerVersionScratchMysqlTest {
    private static final ItemFactory MAIN = ItemFactory.INVENTORY;
    private static final ItemFactory VAULT = ItemFactory.STORAGE;
    private static final int OWNER = 311;

    @Test void staleSnapshotsRollbackAndConcurrentSaves() throws Exception {
        String schema = "bd_container_" + UUID.randomUUID().toString().replace("-", "");
        String url = "jdbc:mysql://127.0.0.1:" + System.getenv("BD_SCRATCH_MYSQL_PORT") + "/";
        var ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, "root", System.getenv("BD_SCRATCH_MYSQL_PASSWORD"));
        try (var root = ds.getConnection(); var sql = root.createStatement()) {
            sql.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
            ds.setUrl(url + schema);
            try (var con = ds.getConnection()) {
                CharacterSaveScratchMysqlTest.setup(con);
                ScriptUtils.executeSqlScript(con, new ClassPathResource("db/migration/V1.12.109__equipment_instance.sql"));
                ScriptUtils.executeSqlScript(con, new ClassPathResource("db/migration/V1.12.118__android_appearance.sql"));
                ScriptUtils.executeSqlScript(con, new ClassPathResource("db/migration/V1.12.119__android_listing_appearance.sql"));
                staleEmptyAndMissing(con);
                retryAcrossContainers(con);
                concurrentSaves(ds, con);
                migrationAndInvalidation(con);
                retireOnce(con);
            } finally {
                sql.execute("DROP DATABASE " + schema);
            }
        }
    }

    private static void staleEmptyAndMissing(Connection con) throws SQLException {
        var oldEmpty = version(con, MAIN);
        var current = version(con, MAIN);
        store(con, MAIN, current, null, 10);
        assertEquals(1, current.revision());
        assertConflict(() -> store(con, MAIN, oldEmpty, null));
        var missing = version(con, MAIN);
        var frozen = current.snapshot();
        store(con, MAIN, current, null, 10, 20);
        assertConflict(() -> store(con, MAIN, missing, null, 10));
        assertConflict(() -> store(con, MAIN, frozen, null));
        assertConflict(() -> ItemStoreService.replace(con, 1, false, OWNER, List.of()));
        assertEquals(List.of(10, 20), contents(con, MAIN));
        store(con, MAIN, current, null);
        assertTrue(contents(con, MAIN).isEmpty());
        assertConflict(() -> store(con, MAIN, oldEmpty, null, 50));
        assertEquals(3, version(con, MAIN).revision());
    }

    private static void retryAcrossContainers(Connection con) throws SQLException {
        var current = version(con, MAIN);
        var vault = version(con, VAULT);
        var staleVault = version(con, VAULT);
        store(con, VAULT, vault, null, 30);
        try (var txn = new CharacterDataStore.SaveTransaction(con)) {
            store(con, MAIN, current, txn.versions(), 40);
            assertConflict(() -> store(con, VAULT, staleVault, txn.versions()));
        }
        assertTrue(con.getAutoCommit());
        assertEquals(3, current.revision());
        assertEquals(1, vault.revision());
        assertTrue(contents(con, MAIN).isEmpty());
        assertEquals(List.of(30), contents(con, VAULT));
        try (var txn = new CharacterDataStore.SaveTransaction(con)) {
            store(con, MAIN, current, txn.versions(), 40);
            store(con, VAULT, vault, txn.versions(), 31);
            assertEquals(3, current.revision());
            assertEquals(1, vault.revision());
            txn.commit();
        }
        assertEquals(4, current.revision());
        assertEquals(2, vault.revision());
        assertEquals(List.of(40), contents(con, MAIN));
        assertEquals(List.of(31), contents(con, VAULT));
    }

    private static void concurrentSaves(UnpooledDataSource ds, Connection check) throws Exception {
        var start = new CyclicBarrier(2);
        try (var threads = Executors.newFixedThreadPool(2)) {
            var left = threads.submit(writer(ds, start, 51));
            var right = threads.submit(writer(ds, start, 52));
            int winner = left.get(30, TimeUnit.SECONDS) + right.get(30, TimeUnit.SECONDS);
            assertTrue(winner == 51 || winner == 52);
            assertEquals(List.of(winner), contents(check, MAIN));
            assertEquals(5, version(check, MAIN).revision());
        }
    }

    private static Callable<Integer> writer(UnpooledDataSource ds, CyclicBarrier start, int amount) {
        return () -> {
            try (var con = ds.getConnection()) {
                var current = version(con, MAIN);
                start.await(15, TimeUnit.SECONDS);
                try {
                    store(con, MAIN, current, null, amount);
                    return amount;
                } catch (SQLException stale) {
                    assertEquals("40001", stale.getSQLState());
                    return 0;
                }
            }
        };
    }

    private static void migrationAndInvalidation(Connection con) throws SQLException {
        try (var sql = con.createStatement()) {
            sql.execute("""
                    INSERT INTO inventoryitems (type, characterid, itemid, inventorytype, position, quantity, owner, flag, giftFrom)
                    VALUES (9, 311, 2000000, 2, 1, 55, '', 0, '')
                    """);
        }
        ScriptUtils.executeSqlScript(con, new ClassPathResource("db/migration/V1.12.111__item_container_version.sql"));
        assertEquals(5, version(con, MAIN).revision());
        var packageVersion = version(con, ItemFactory.DUEY);
        assertEquals(1, packageVersion.revision());
        assertConflict(() -> store(con, ItemFactory.DUEY, new ItemContainerVersion(), null));
        try (var txn = new CharacterDataStore.SaveTransaction(con)) {
            ItemContainerVersion.invalidate(con, ItemFactory.DUEY, OWNER);
        }
        assertEquals(1, version(con, ItemFactory.DUEY).revision());
        try (var txn = new CharacterDataStore.SaveTransaction(con)) {
            ItemContainerVersion.invalidate(con, ItemFactory.DUEY, OWNER);
            txn.commit();
        }
        assertConflict(() -> store(con, ItemFactory.DUEY, packageVersion, null));
        assertEquals(List.of(55), contents(con, ItemFactory.DUEY));
    }

    private static void retireOnce(Connection con) throws SQLException {
        var merchant = ItemFactory.MERCHANT;
        var receipt = version(con, merchant);
        var oldSeller = version(con, merchant);
        try (var txn = new CharacterDataStore.SaveTransaction(con)) {
            receipt.retire(con, merchant, OWNER);
        }
        assertEquals(oldSeller.revision(), version(con, merchant).revision());
        try (var txn = new CharacterDataStore.SaveTransaction(con)) {
            receipt.retire(con, merchant, OWNER);
            txn.commit();
        }
        assertConflict(() -> store(con, merchant, oldSeller, null));
        try (var txn = new CharacterDataStore.SaveTransaction(con)) {
            assertConflict(() -> receipt.retire(con, merchant, OWNER));
        }
    }

    private static void assertConflict(Executable action) {
        assertEquals("40001", assertThrows(SQLException.class, action).getSQLState());
    }

    private static ItemContainerVersion version(Connection con, ItemFactory factory) throws SQLException {
        var holder = new ItemContainerVersion();
        ItemStoreService.load(con, factory, OWNER, null, holder);
        return holder;
    }

    private static List<Integer> contents(Connection con, ItemFactory factory) throws SQLException {
        return ItemStoreService.load(con, factory, OWNER, null, null).stream()
                .map(ItemStoreRow::getQuantity).sorted().toList();
    }

    private static void store(Connection con, ItemFactory factory, ItemContainerVersion version,
                              ItemContainerVersion.Batch batch, int... amounts) throws SQLException {
        var rows = new ArrayList<ItemStoreRow>();
        for (int amount : amounts) {
            var row = new ItemStoreRow();
            row.setPosition(rows.size() + 1);
            row.setQuantity(amount);
            row.setItemId(2000000);
            row.setInventoryType(2);
            row.setOwner("");
            row.setPetId(-1);
            row.setGiftFrom("");
            rows.add(row);
        }
        ItemStoreService.replace(con, factory.getValue(), factory.isAccountStore(), OWNER, rows, version, batch);
    }
}
