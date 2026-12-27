package org.gms.service;

import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.gms.client.Character;
import org.gms.client.inventory.AndroidPair;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ItemFactory;
import org.gms.client.inventory.ItemMarket;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.entity.ItemStoreRow;
import org.gms.dao.mapper.ItemStoreMapper;
import org.gms.server.ItemInformationProvider;
import org.gms.util.DatabaseConnection;
import org.gms.util.Pair;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 仅在项目指定的回环隔离端口使用随机库，所有样本均为本测试新建。 */
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
@org.junit.jupiter.api.extension.ExtendWith(org.gms.support.OfflineGameContext.class)
class ItemInstanceScratchMysqlTest {
    @Test void identitySurvivesSaveWearTransferAndRollbackWithoutRevivingStaleCopies() throws Exception {
        String schema = "bd_gear_test_" + UUID.randomUUID().toString().replace("-", "");
        String url = "jdbc:mysql://127.0.0.1:" + System.getenv("BD_SCRATCH_MYSQL_PORT") + "/";
        var ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, "root", System.getenv("BD_SCRATCH_MYSQL_PASSWORD"));
        try (var root = ds.getConnection(); var sql = root.createStatement()) {
            sql.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
            ds.setUrl(url + schema);
            try (var con = ds.getConnection();
                 var provider = mockStatic(ItemInformationProvider.class);
                 var db = mockStatic(DatabaseConnection.class)) {
                var info = mock(ItemInformationProvider.class);
                provider.when(ItemInformationProvider::getInstance).thenReturn(info);
                db.when(DatabaseConnection::getConnection).thenAnswer(call -> ds.getConnection());
                CharacterSaveScratchMysqlTest.setup(con);
                long id = migrate(con);
                verifyTransfers(con, id);
                verifyMarkets(con, id);
                verifyAndroidAppearance(con);
                concurrentRegistration(ds, con);
                concurrentRebind(ds, con);
            } finally {
                sql.execute("DROP DATABASE " + schema);
            }
        }
    }

    // 让四个互不共享装备的角色同时停在外键置空后。绑定不能扫描别的事务留下的 NULL。
    private static void concurrentRebind(UnpooledDataSource ds, Connection check) throws Exception {
        var barrier = new java.util.concurrent.CyclicBarrier(4);
        var groups = new java.util.ArrayList<List<ItemStoreRow>>();
        try (var sql = check.prepareStatement("INSERT INTO inventoryitems "
                + "(inventoryitemid,type,characterid,itemid,inventorytype,position,quantity,owner,flag,giftFrom) "
                + "VALUES (?,1,?,1302000,1,?,1,'',0,'')")) {
            for (int actor = 800; actor < 804; actor++) {
                var rows = new java.util.ArrayList<ItemStoreRow>();
                for (int slot = 1; slot <= 5; slot++) {
                    var row = new ItemStoreRow();
                    row.setInventoryItemId(920000L + actor * 10L + slot);
                    row.setInstanceId(8589934592L + row.getInventoryItemId());
                    row.setStoreOwner(actor);
                    row.setItemId(1302000);
                    row.setClaimKey(UUID.randomUUID().toString());
                    sql.setLong(1, row.getInventoryItemId());
                    sql.setInt(2, actor);
                    sql.setInt(3, slot);
                    sql.executeUpdate();
                    rows.add(row);
                }
                int owner = actor;
                int added = BorrowedMapper.call(check, ItemStoreMapper.class, m -> m.insertInstances(1, owner, rows));
                assertEquals(rows.size(), added);
                groups.add(rows);
            }
        }
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(4)) {
            var results = new java.util.ArrayList<java.util.concurrent.Future<Void>>();
            for (var rows : groups) {
                results.add(pool.submit(() -> {
                    int owner = rows.getFirst().getStoreOwner();
                    try (var con = ds.getConnection();
                         var clear = con.prepareStatement("UPDATE bd_equipment_instance "
                                 + "SET inventory_item_id=NULL WHERE instance_id=?")) {
                        con.setTransactionIsolation(Connection.TRANSACTION_READ_UNCOMMITTED);
                        con.setAutoCommit(false);
                        for (int pass = 0; pass < 5; pass++) {
                            for (var row : rows) {
                                clear.setLong(1, row.getInstanceId());
                                assertEquals(1, clear.executeUpdate());
                            }
                            barrier.await(10, java.util.concurrent.TimeUnit.SECONDS);
                            int bound = BorrowedMapper.call(con, ItemStoreMapper.class, m -> m.bindInstances(1, owner, rows));
                            assertEquals(rows.size(), bound);
                            con.commit();
                        }
                    }
                    return null;
                }));
            }
            for (var result : results) result.get(30, java.util.concurrent.TimeUnit.SECONDS);
        }
        assertEquals(20, scalar(check, "SELECT COUNT(*) FROM bd_equipment_instance s JOIN inventoryitems i "
                + "ON s.inventory_item_id=i.inventoryitemid WHERE s.store_owner BETWEEN 800 AND 803 "
                + "AND s.store_owner=i.characterid AND s.instance_id=8589934592+i.inventoryitemid"));
    }

    private static void concurrentRegistration(UnpooledDataSource ds, Connection check) throws Exception {
        try (var sql = check.createStatement()) {
            sql.execute("""
                    INSERT INTO inventoryitems
                        (inventoryitemid,type,characterid,itemid,inventorytype,position,quantity,owner,flag,giftFrom)
                    VALUES (910001,1,701,1302000,1,1,1,'',0,''), (910002,1,701,1302000,1,2,1,'',0,'')
                    """);
            sql.execute("INSERT INTO inventoryequipment (inventoryitemid) VALUES (910001),(910002)");
        }
        var barrier = new java.util.concurrent.CyclicBarrier(8);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(8)) {
            var results = new java.util.ArrayList<java.util.concurrent.Future<List<String>>>();
            for (int n = 0; n < 8; n++) {
                results.add(pool.submit(() -> {
                    try (var con = ds.getConnection()) {
                        // 模拟八个登录请求都已看见缺失映射，一起进入补登记语句。
                        barrier.await(15, java.util.concurrent.TimeUnit.SECONDS);
                        BorrowedMapper.call(con, ItemStoreMapper.class,
                                m -> m.claimMissing(1, false, 701, List.of(910002L, 910001L)));
                        var rows = ItemStoreService.load(con, ItemFactory.INVENTORY, 701, null, new ItemContainerVersion());
                        assertEquals(2, rows.size());
                        return rows.stream().map(r -> {
                            assertNotNull(r.getClaimKey());
                            assertEquals(8589934592L + r.getInventoryItemId(), r.getInstanceId());
                            return r.getClaimKey();
                        }).sorted().toList();
                    }
                }));
            }
            var first = results.getFirst().get(30, java.util.concurrent.TimeUnit.SECONDS);
            assertNotEquals(first.get(0), first.get(1));
            for (var result : results) assertEquals(first, result.get(30, java.util.concurrent.TimeUnit.SECONDS));
        }
        assertEquals(2, scalar(check, "SELECT COUNT(*) FROM bd_equipment_instance WHERE store_owner=701"));
    }

    private static long migrate(Connection con) throws SQLException {
        try (var sql = con.createStatement()) {
            sql.execute("""
                    CREATE TABLE equip_element_enchant (
                        inventory_item_id BIGINT PRIMARY KEY COMMENT '隔离测试旧物品号',
                        character_id INT NOT NULL COMMENT '隔离测试附魔所属角色'
                    ) ENGINE=InnoDB COMMENT='隔离测试装备附魔'
                    """);
            sql.execute("""
                    INSERT INTO inventoryitems
                        (inventoryitemid,type,characterid,itemid,inventorytype,position,quantity,owner,flag,giftFrom)
                    VALUES (21,1,101,1302000,1,1,1,'',0,''), (22,1,201,1302000,1,1,1,'',0,''),
                           (23,1,301,1302000,1,1,1,'',0,'')
                    """);
            sql.execute("INSERT INTO inventoryequipment (inventoryitemid) VALUES (21),(22),(23),(23)");
            sql.execute("INSERT INTO equip_element_enchant VALUES (21,101),(22,101),(23,301),(24,101)");
        }
        var migration = new ClassPathResource("db/migration/V1.12.109__equipment_instance.sql");
        ScriptUtils.executeSqlScript(con, migration);
        assertEquals(0, scalar(con, "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() "
                + "AND table_name='bd_equipment_instance' AND column_name='listing_id'"));
        var listings = new ClassPathResource("db/migration/V1.12.110__equipment_listing.sql");
        ScriptUtils.executeSqlScript(con, listings);
        ScriptUtils.executeSqlScript(con, listings);
        var styles = new ClassPathResource("db/migration/V1.12.118__android_appearance.sql");
        ScriptUtils.executeSqlScript(con, styles);
        ScriptUtils.executeSqlScript(con, styles);
        var listingStyles = new ClassPathResource("db/migration/V1.12.119__android_listing_appearance.sql");
        ScriptUtils.executeSqlScript(con, listingStyles);
        ScriptUtils.executeSqlScript(con, listingStyles);
        assertEquals(2, scalar(con, "SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema=DATABASE() "
                + "AND table_name='bd_equipment_instance' AND index_name='uk_equipment_listing' AND non_unique=0"));
        ScriptUtils.executeSqlScript(con, migration);
        long id = scalar(con, "SELECT instance_id FROM bd_equipment_instance WHERE inventory_item_id = 21");
        assertTrue(id > 4294967295L);
        assertEquals(101, enchantOwner(con, id));
        assertEquals(3, scalar(con, "SELECT COUNT(*) FROM equip_element_enchant WHERE inventory_item_id IN (22,23,24)"));
        assertThrows(SQLException.class, () -> ItemFactory.INVENTORY.loadItems(301, false));
        return id;
    }

    private static void verifyTransfers(Connection con, long id) throws SQLException {
        var main = ItemFactory.INVENTORY;
        var bag = ItemFactory.BAG_EQUIP;
        var firstVersion = new ItemContainerVersion();
        Item item = main.loadItems(101, false, firstVersion).getFirst().getLeft();
        assertEquals(id, item.getEquipmentInstanceId());
        item.setPosition((short) -11);
        save(con, main, 101, item, firstVersion);
        assertEquals(21, load(con, main, 101).getInventoryItemId());
        assertEquals(id, main.loadItems(101, true).getFirst().getLeft().getEquipmentInstanceId());
        assertThrows(SQLException.class, () -> save(con, main, 102, item));
        assertThrows(SQLException.class, () -> main.saveItems(List.of(
                new Pair<>(item, InventoryType.EQUIPPED), new Pair<>(item, InventoryType.EQUIP)), 101, con, firstVersion, null));

        // 接收方先写，随后外层回滚。物理键、持有凭据和附魔归属一并还原。
        var otherSession = new ItemContainerVersion();
        main.loadItems(con, 101, false, otherSession);
        long sourceRevision = firstVersion.revision();
        Item incoming = item.copyForTransfer();
        incoming.setPosition((short) 2);
        bag.receive(incoming, 101);
        con.setAutoCommit(false);
        save(con, bag, 101, incoming);
        assertFalse(con.getAutoCommit());
        assertEquals(0, enchantOwner(con, id));
        assertEquals(id, load(con, bag, 101).getInstanceId());
        con.rollback();
        con.setAutoCommit(true);
        assertEquals(101, enchantOwner(con, id));
        assertEquals(21, load(con, main, 101).getInventoryItemId());

        assertEquals(sourceRevision, firstVersion.revision());
        save(con, bag, 101, incoming);
        assertEquals(sourceRevision + 1, firstVersion.revision());
        assertThrows(SQLException.class, () -> main.saveItems(List.of(), 101, con, otherSession, null));
        // 移交成功的真实持有者仍可继续保存，其他会话读取的旧空/缺项列表一律拒绝。
        main.saveItems(List.of(), 101, con, firstVersion, null);
        assertTrue(main.loadItems(101, false).isEmpty());
        assertNotEquals(21, load(con, bag, 101).getInventoryItemId());
        assertThrows(SQLException.class, () -> save(con, main, 101, item, firstVersion));
        Item forgedBranch = item.copyForTransfer();
        main.receive(forgedBranch, 102);
        assertThrows(SQLException.class, () -> save(con, main, 102, forgedBranch));

        // 发出方先保存空快照，只有该物件的实际后继可以重新绑定。
        var bagVersion = new ItemContainerVersion();
        Item stored = bag.loadItems(101, false, bagVersion).getFirst().getLeft();
        bag.saveItems(List.of(), 101, con, bagVersion, null);
        assertThrows(SQLException.class, () -> save(con, bag, 101, stored, bagVersion));
        Item received = InventoryTransfer.copy(stored);
        assertNotNull(received);
        main.receive(received, 102);
        var receivedVersion = new ItemContainerVersion();
        save(con, main, 102, received, receivedVersion);
        assertEquals(id, load(con, main, 102).getInstanceId());
        assertEquals(102, enchantOwner(con, id));
        assertThrows(SQLException.class, () -> save(con, main, 101, item, firstVersion));

        // 已绑定和新装备同批保存，后者使用自增键并获得独立实例。
        Item fresh = new Equip(1302000, (short) 3);
        long key = load(con, main, 102).getInventoryItemId();
        main.saveItems(List.of(new Pair<>(received, InventoryType.EQUIP), new Pair<>(fresh, InventoryType.EQUIP)), 102, con, receivedVersion, null);
        assertEquals(key, scalar(con, "SELECT inventory_item_id FROM bd_equipment_instance WHERE instance_id = " + id));
        var result = main.loadItems(102, false);
        assertEquals(2, result.size());
        assertEquals(2, result.stream().map(r -> r.getLeft().getEquipmentInstanceId()).distinct().count());
        assertTrue(result.stream().anyMatch(r -> r.getLeft().getEquipmentInstanceId() == fresh.getEquipmentInstanceId()));
    }

    private static void verifyMarkets(Connection con, long id) throws SQLException {
        var main = ItemFactory.INVENTORY;
        Item source = main.loadItems(102, false).stream().map(Pair::getLeft)
                .filter(item -> item.getEquipmentInstanceId() == id).findFirst().orElseThrow();
        assertThrows(SQLException.class, () -> ItemMarket.AUCTION.hold(con, 33, 102, source));
        con.setAutoCommit(false);
        ItemMarket.AUCTION.hold(con, 33, 102, source);
        assertEquals(0, enchantOwner(con, id));
        assertNotNull(ItemMarket.AUCTION.find(con, 33, source.getItemId()));
        assertNull(ItemMarket.MTS.find(con, 33, source.getItemId()));
        con.rollback();
        assertTrue(ItemMarket.AUCTION.stillHeldBySource(con, source));
        assertNull(ItemMarket.AUCTION.find(con, 33, source.getItemId()));
        assertEquals(102, enchantOwner(con, id));

        ItemMarket.AUCTION.hold(con, 33, 102, source);
        con.commit();
        assertFalse(ItemMarket.AUCTION.stillHeldBySource(con, source));
        assertThrows(SQLException.class, () -> ItemMarket.AUCTION.find(con, 33, 1002000));
        var relisted = new Equip(1302000, (short) 1);
        ItemMarket.AUCTION.restore(relisted, ItemMarket.AUCTION.find(con, 33, 1302000));
        ItemMarket.AUCTION.hold(con, 34, 102, relisted);
        con.commit();
        assertNull(ItemMarket.AUCTION.find(con, 33, 1302000));
        var claimed = new Equip(1302000, (short) 1);
        ItemMarket.AUCTION.restore(claimed, ItemMarket.AUCTION.find(con, 34, 1302000));
        main.receive(claimed, 103);
        save(con, main, 103, claimed);
        con.commit();
        assertEquals(id, load(con, main, 103).getInstanceId());
        assertEquals(103, enchantOwner(con, id));
        assertNull(ItemMarket.AUCTION.find(con, 34, 1302000));
        assertThrows(SQLException.class, () -> save(con, main, 102, source));
        con.rollback();
        ItemMarket.MTS.hold(con, 34, 103, claimed);
        con.commit();
        assertEquals(id, ItemMarket.MTS.find(con, 34, 1302000).getInstanceId());
        assertFalse(ItemMarket.MTS.stillHeldBySource(con, claimed));
        var transfer = new Equip(1302000, (short) 1);
        ItemMarket.MTS.restore(transfer, ItemMarket.MTS.find(con, 34, 1302000));
        main.receive(transfer, 104);
        var targetVersion = new ItemContainerVersion();
        ItemMarket.MTS.deliver(con, 34, 104, transfer, targetVersion, new ItemContainerVersion.Batch());
        con.rollback();
        assertEquals(0, targetVersion.revision());
        assertNotNull(ItemMarket.MTS.find(con, 34, 1302000));
        assertFalse(ItemMarket.MTS.delivered(con, 104, transfer));
        var receipt = new ItemContainerVersion.Batch();
        ItemMarket.MTS.deliver(con, 34, 104, transfer, targetVersion, receipt);
        con.commit();
        receipt.committed();
        assertEquals(1, targetVersion.revision());
        assertTrue(ItemMarket.MTS.delivered(con, 104, transfer));
        assertEquals(104, enchantOwner(con, id));
        assertNull(ItemMarket.MTS.find(con, 34, 1302000));
        con.setAutoCommit(true);

        // 领取后尚未发生整包存档就再次转手，应推进领取人的真实会话，拒绝独立旧快照。
        var stale = new ItemContainerVersion();
        main.loadItems(con, 104, false, stale);
        var onward = transfer.copyForTransfer();
        main.receive(onward, 105);
        save(con, main, 105, onward);
        assertEquals(2, targetVersion.revision());
        assertEquals(105, enchantOwner(con, id));
        assertThrows(SQLException.class, () -> main.saveItems(List.of(), 104, con, stale, null));
        main.saveItems(List.of(), 104, con, targetVersion, null);
        assertEquals(3, targetVersion.revision());
        assertEquals(id, load(con, main, 105).getInstanceId());
    }

    private static void verifyAndroidAppearance(Connection con) throws SQLException {
        var main = ItemFactory.INVENTORY;
        var version = new ItemContainerVersion();
        var robot = new Equip(1662000, (short) -1200);
        long instance = robot.getEquipmentInstanceId();
        save(con, main, 106, robot, version);
        assertEquals(0, load(con, main, 106).getAndroidAppearance());

        var owner = mock(Character.class);
        var worn = new Inventory(owner, InventoryType.EQUIPPED, (short) 0);
        when(owner.getInventory(InventoryType.EQUIPPED)).thenReturn(worn);
        worn.addItemFromDB(robot);
        worn.addItemFromDB(new Equip(1672000, (short) -61));
        assertTrue(AndroidPair.change(owner, 1662000, instance, 0, 0x010101));
        save(con, main, 106, robot, version);
        var loaded = (Equip) main.loadItems(106, false).getFirst().getLeft();
        assertEquals(instance, loaded.getEquipmentInstanceId());
        assertEquals(0x010101, loaded.getAndroidAppearance());

        assertTrue(AndroidPair.change(owner, 1662000, instance, 0x010101, 1));
        worn.removeSlot((short) -1200);
        robot.setPosition((short) 1);
        con.setAutoCommit(false);
        try {
            ItemMarket.MTS.hold(con, 35, 106, robot);
            var listing = ItemMarket.MTS.find(con, 35, 1662000);
            assertEquals(instance, listing.getInstanceId());
            assertEquals(1, listing.getAndroidAppearance());
        } finally {
            con.rollback();
            con.setAutoCommit(true);
        }
        assertEquals(0x010101, load(con, main, 106).getAndroidAppearance());
    }

    private static long enchantOwner(Connection con, long id) throws SQLException {
        return scalar(con, "SELECT character_id FROM equip_element_enchant WHERE inventory_item_id = " + id);
    }

    private static long scalar(Connection con, String query) throws SQLException {
        try (var sql = con.createStatement(); var rs = sql.executeQuery(query)) {
            assertTrue(rs.next());
            long value = rs.getLong(1);
            assertFalse(rs.next());
            return value;
        }
    }

    private static void save(Connection con, ItemFactory type, int owner, Item item) throws SQLException {
        save(con, type, owner, item, new ItemContainerVersion());
    }

    private static void save(Connection con, ItemFactory type, int owner, Item item, ItemContainerVersion version)
            throws SQLException {
        InventoryType tab = item.getPosition() < 0 ? InventoryType.EQUIPPED : InventoryType.EQUIP;
        type.saveItems(List.of(new Pair<>(item, tab)), owner, con, version, new ItemContainerVersion.Batch());
    }

    private static ItemStoreRow load(Connection con, ItemFactory type, int owner) throws SQLException {
        List<ItemStoreRow> rows = BorrowedMapper.call(con, ItemStoreMapper.class,
                mapper -> mapper.load(type.getValue(), type.isAccountStore(), owner, null, false));
        assertEquals(1, rows.size());
        return rows.getFirst();
    }
}
