package org.gms.service;

import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.ItemFactory;
import org.gms.dao.entity.ItemStoreRow;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** 与同角色抢同一件装备不同，这里模拟多个离线新角色同时进入角色列表及频道。 */
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
class FirstLoginScratchMysqlTest {
    @Test void differentOwnersRegisterEquipmentOnConcurrentFirstLogin() throws Exception {
        String schema = "bd_login_test_" + UUID.randomUUID().toString().replace("-", "");
        String url = "jdbc:mysql://127.0.0.1:" + System.getenv("BD_SCRATCH_MYSQL_PORT") + "/";
        var ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, "root", System.getenv("BD_SCRATCH_MYSQL_PASSWORD"));
        try (var root = ds.getConnection(); var sql = root.createStatement()) {
            sql.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
            ds.setUrl(url + schema);
            try (var con = ds.getConnection()) {
                CharacterSaveScratchMysqlTest.setup(con);
                for (var step : List.of("V1.12.109__equipment_instance", "V1.12.110__equipment_listing",
                        "V1.12.118__android_appearance", "V1.12.119__android_listing_appearance")) {
                    ScriptUtils.executeSqlScript(con, new ClassPathResource("db/migration/" + step + ".sql"));
                }
                firstLogins(ds, con, 8, 8);
            } finally {
                sql.execute("DROP DATABASE " + schema);
            }
        }
    }

    static void firstLogins(UnpooledDataSource ds, Connection check, int clients, int rounds) throws Exception {
        int count = clients * rounds;
        // 角色列表与进频道都加载完整容器，另核对仅穿戴预览不会改变登记结果。
        try (var item = check.prepareStatement("""
                INSERT INTO inventoryitems (type,characterid,itemid,inventorytype,position,quantity,owner,flag,giftFrom)
                VALUES (1,?,1302000,?,?,1,'',0,'')
                """); var sql = check.createStatement()) {
            for (int owner = 1; owner <= count; owner++) {
                for (int slot : List.of(-5, -6, -7, -11, 1)) {
                    item.setInt(1, owner);
                    item.setInt(2, slot < 0 ? -1 : 1);
                    item.setInt(3, slot);
                    item.addBatch();
                }
            }
            item.executeBatch();
            assertEquals(count * 5, sql.executeUpdate("INSERT INTO inventoryequipment (inventoryitemid) "
                    + "SELECT inventoryitemid FROM inventoryitems"));
        }
        var barrier = new CyclicBarrier(clients);
        try (var pool = Executors.newFixedThreadPool(clients)) {
            var results = new ArrayList<Future<Void>>();
            for (int n = 1; n <= clients; n++) {
                int start = n;
                results.add(pool.submit(() -> {
                    try (var con = ds.getConnection()) {
                        assertTrue(con.getAutoCommit());
                        for (int owner = start; owner <= count; owner += clients) {
                            barrier.await(10, TimeUnit.SECONDS);
                            var version = new ItemContainerVersion();
                            var full = claims(owner, ItemStoreService.load(con, ItemFactory.INVENTORY, owner, null, version));
                            assertEquals(5, full.size());
                            var preview = ItemStoreService.load(con, ItemFactory.INVENTORY, owner,
                                    (int) InventoryType.EQUIPPED.getType(), null);
                            assertEquals(4, preview.size());
                            var first = claims(owner, preview);
                            assertTrue(full.entrySet().containsAll(first.entrySet()));
                            assertEquals(1, version.revision());
                            var next = new ItemContainerVersion();
                            assertEquals(full, claims(owner, ItemStoreService.load(con, ItemFactory.INVENTORY, owner, null, next)));
                            assertEquals(version.revision(), next.revision());
                        }
                    }
                    return null;
                }));
            }
            for (var result : results) result.get(30, TimeUnit.SECONDS);
        }
        try (var sql = check.createStatement(); var rs = sql.executeQuery("""
                SELECT COUNT(*), COUNT(DISTINCT inventory_item_id), COUNT(DISTINCT claim_key)
                FROM bd_equipment_instance
                """)) {
            assertTrue(rs.next());
            for (int i = 1; i <= 3; i++) assertEquals(count * 5, rs.getInt(i));
        }
    }

    private static Map<Long, String> claims(int owner, List<ItemStoreRow> rows) {
        var claims = new HashMap<Long, String>();
        for (var row : rows) {
            assertEquals(owner, row.getStoreOwner());
            assertEquals(owner, row.getCharacterId());
            assertEquals(8589934592L + row.getInventoryItemId(), row.getInstanceId());
            assertNotNull(row.getClaimKey());
            assertNull(claims.put(row.getInstanceId(), row.getClaimKey()));
        }
        return claims;
    }
}
