package org.gms.server.maps;

import org.apache.ibatis.datasource.pooled.PooledDataSource;
import org.gms.client.Character;
import org.gms.client.Family;
import org.gms.client.FamilyEntry;
import org.gms.client.SkillMacro;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ItemFactory;
import org.gms.config.GameConfig;
import org.gms.constants.skills.ILArchMage;
import org.gms.manager.ServerManager;
import org.gms.server.CashShop;
import org.gms.server.Storage;
import org.gms.util.DatabaseConnection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mockStatic;

/**
 * 只在随机隔离库建立附属存档。角色主表和基础背包由持续战斗夹具预置。
 * 生产 Pet.saveToDb 另借一条连接，存档池必须为每条并发存档线程预留第二个连接。
 */
final class EncryptedSaveFixture {
    private final String schema;
    private final long[] wornIds;
    private final int players;

    private EncryptedSaveFixture(String schema, int players) {
        this.schema = schema;
        this.players = players;
        this.wornIds = new long[players + 1];
    }

    static EncryptedSaveFixture populate(Connection db, MapleMapBroadcastFixture scene, int players,
                                         PooledDataSource pool) throws Exception {
        assertNull(ServerManager.getApplicationContext());
        assertTrue(players > 0 && players <= 1000 && players <= scene.clients.length);
        String name = db.getCatalog();
        assertNotNull(name);
        assertTrue(name.matches("bd_wire_[0-9a-f]{32}"), "Requires a fresh wire-test schema");
        String prefix = "jdbc:mysql://127.0.0.1:" + System.getenv("BD_SCRATCH_MYSQL_PORT") + "/" + name;
        assertTrue(pool.getUrl().startsWith(prefix + "?"));
        MapleMapNetworkCombatTest.verifyInstance(db);
        try (Connection check = pool.getConnection()) {
            assertEquals(name, check.getCatalog());
            MapleMapNetworkCombatTest.verifyInstance(check);
        }
        var fixture = new EncryptedSaveFixture(name, players);
        fixture.seed(db);
        if (Boolean.getBoolean("maple.login")) return fixture;
        // 仅本线程构造角色的读路径。每个存档工作线程由驱动单独绑定至相同连接池。
        try (var connections = mockStatic(DatabaseConnection.class)) {
            connections.when(DatabaseConnection::getConnection).thenAnswer(ignored -> pool.getConnection());
            for (int id = 1; id <= players; id++) fixture.attach(scene.clients[id - 1].getPlayer(), id);
        }
        return fixture;
    }

    private void seed(Connection db) throws Exception {
        for (String script : List.of("V1.0.12__create_family", "V1.0.29__create_pets",
                "V1.0.45__create_storages", "V1.0.47__create_wishlists",
                "V1.9.2__add_wishlists_inventoryitems_index", "V1.12.112__mts_settlement")) {
            var ddl = new ResourceDatabasePopulator(new ClassPathResource("db/migration/" + script + ".sql"));
            ddl.setCommentPrefixes("--", "#");
            ddl.populate(db);
        }
        try (var sql = db.createStatement()) {
            assertEquals(players, sql.executeUpdate("""
                    INSERT INTO accounts (id,name,banned,nxCredit,maplePoint,nxPrepaid)
                    SELECT accountid,name,1,1000+id,2000+id,3000+id FROM characters
                    """));
            // 三种编号故意不同，避免把角色号误作仓库号或宠物号也能通过。
            assertEquals(players, sql.executeUpdate("""
                    INSERT INTO storages (storageid,accountid,world,slots,meso)
                    SELECT 20000+id,accountid,0,8,0 FROM characters
                    """));
            assertEquals(players, sql.executeUpdate("""
                    INSERT INTO pets (petid,name,level,closeness,fullness,summoned)
                    SELECT 10000+id,CONCAT('pet',id),1,0,100,1 FROM characters
                    """));
            assertEquals(players, sql.executeUpdate("""
                    INSERT INTO family_character (cid,familyid,seniorid)
                    SELECT id,30000+id,0 FROM characters
                    """));
        }
    }

    void attach(Character player, int id) {
        assertEquals(id, player.getId());
        assertEquals(id, player.getAccountId());
        var storage = Storage.loadOrCreateFromDB(id, 0);
        assertTrue(storage.store(new Item(4000000, (short) 1, (short) 1)));
        player.setStorage(storage);

        var shop = new CashShop(id, id, 0);
        assertEquals(1000 + id, shop.getCash(CashShop.NX_CREDIT));
        assertTrue(shop.getWishList().isEmpty());
        assertTrue(shop.addToInventory(new Item(5050000, (short) 1, (short) 1)));
        player.setCashShop(shop);

        var petItem = new Item(5000000, (short) 1, (short) 1, 10000 + id);
        assertNotNull(petItem.getPet());
        assertTrue(petItem.getPet().isSummoned());
        player.getInventory(InventoryType.CASH).addItemFromDB(petItem);
        player.addPet(petItem.getPet());

        var worn = new Equip(1001000, (short) -1);
        wornIds[id] = worn.getEquipmentInstanceId();
        player.getInventory(InventoryType.EQUIPPED).addItemFromDB(worn);

        var family = new Family(30000 + id, 0);
        var entry = new FamilyEntry(family, id, player.getName(), player.getLevel(), player.getJob());
        family.setLeader(entry);
        entry.setCharacter(player);
    }

    /** 两轮存档均要有实质变化，检查版本、覆盖、空洞位置与归属。 */
    void dirty(Character player, int cycle) {
        assertTrue(cycle == 1 || cycle == 2);
        int id = player.getId();
        var storage = player.getStorage();
        storage.setMeso(100000L * cycle + id);
        storage.getItem((byte) 0).setQuantity((short) (10 + cycle));
        player.setUsedStorage();

        var shop = player.getCashShop();
        shop.gainCash(CashShop.NX_CREDIT, 10 * cycle);
        shop.gainCash(CashShop.MAPLE_POINT, cycle);
        shop.gainCash(CashShop.NX_PREPAID, -cycle);
        shop.getInventory().get(0).setQuantity((short) (5 + cycle));
        shop.clearWishList();
        shop.addToWishList(10000000 + cycle * 10000 + id);

        var pet = player.getPet(0);
        pet.setTameness(id + 10 * cycle);
        pet.setFullness(100 - cycle);
        var family = player.getFamilyEntry();
        family.setReputation(id + cycle);
        family.setTodaysRep(cycle);
        family.setTotalReputation(id + cycle * 10);

        var worn = (Equip) player.getInventory(InventoryType.EQUIPPED).getItem((short) -1);
        assertEquals(wornIds[id], worn.getEquipmentInstanceId());
        worn.setMatk((short) (100 + cycle));
        player.updateMacros(2, new SkillMacro(ILArchMage.BIG_BANG, ILArchMage.CHAIN_LIGHTNING, 0,
                "cast" + cycle, 1, 2));
    }

    void verify(Connection db) throws SQLException {
        verify(db, 2);
    }

    void verify(Connection db, int saves) throws SQLException {
        assertEquals(schema, db.getCatalog());
        int cashType = (GameConfig.getServerBoolean("use_joint_cash_shop_inventory")
                ? ItemFactory.CASH_OVERALL : ItemFactory.CASH_EXPLORER).getValue();
        // 每项都校验全体唯一角色，第二轮的回读值不能由初始行或第一轮快照满足。
        check(db, "SELECT id AS cid FROM accounts WHERE nxCredit=1030+id AND maplePoint=2003+id"
                + " AND nxPrepaid=2997+id AND mts_wallet_version=0");
        check(db, "SELECT charid AS cid FROM wishlists GROUP BY charid HAVING COUNT(*)=1"
                + " AND MIN(sn)=10020000+charid");
        check(db, "SELECT cid FROM family_character WHERE familyid=30000+cid AND reputation=cid+2"
                + " AND todaysrep=2 AND totalreputation=cid+20");
        check(db, "SELECT characterid AS cid FROM skillmacros GROUP BY characterid HAVING COUNT(*)=1"
                + " AND MIN(position)=2 AND MIN(skill1)=" + ILArchMage.BIG_BANG
                + " AND MIN(skill2)=" + ILArchMage.CHAIN_LIGHTNING
                + " AND MIN(skill3)=0 AND MIN(name)='cast2' AND MIN(shout)=1");
        check(db, """
                SELECT i.characterid AS cid FROM inventoryitems i JOIN pets p ON p.petid=i.petid
                WHERE i.type=1 AND i.inventorytype=5 AND i.position=1 AND i.itemid=5000000
                  AND i.petid=10000+i.characterid AND p.name=CONCAT('pet',i.characterid)
                  AND p.summoned=1 AND p.closeness=i.characterid+20 AND p.fullness=98
                """);
        check(db, """
                SELECT s.accountid AS cid FROM storages s
                JOIN inventoryitems i ON i.type=2 AND i.accountid=s.storageid
                JOIN bd_item_container_version v ON v.store_type=2 AND v.store_owner=s.storageid
                WHERE s.storageid=20000+s.accountid AND s.world=0 AND s.slots=8 AND s.meso=200000+s.accountid
                  AND i.itemid=4000000 AND i.inventorytype=4 AND i.quantity=12 AND v.revision=2
                """);
        check(db, """
                SELECT i.accountid AS cid FROM inventoryitems i
                JOIN bd_item_container_version v ON v.store_type=i.type AND v.store_owner=i.accountid
                WHERE i.itemid=5050000 AND i.inventorytype=5 AND i.quantity=7 AND v.revision=%d AND i.type=%d
                """.formatted(saves, cashType));
        try (var sql = db.createStatement();
             var rows = sql.executeQuery("""
                     SELECT i.characterid, b.instance_id FROM inventoryitems i
                     JOIN inventoryequipment e USING(inventoryitemid)
                     JOIN bd_equipment_instance b ON b.inventory_item_id=i.inventoryitemid
                     WHERE i.type=1 AND i.inventorytype=-1 AND i.position=-1 AND i.itemid=1001000
                       AND b.store_type=1 AND b.store_owner=i.characterid AND e.matk=102
                     ORDER BY i.characterid
                     """)) {
            for (int id = 1; id <= players; id++) {
                assertTrue(rows.next());
                assertEquals(id, rows.getInt(1));
                assertEquals(wornIds[id], rows.getLong(2));
            }
            assertFalse(rows.next());
        }
    }

    private void check(Connection db, String query) throws SQLException {
        try (var sql = db.createStatement();
             var rows = sql.executeQuery("SELECT COUNT(*), COUNT(DISTINCT cid), MIN(cid), MAX(cid) FROM ("
                     + query + ") verified")) {
            assertTrue(rows.next());
            assertEquals(players, rows.getInt(1), query);
            assertEquals(players, rows.getInt(2), query);
            assertEquals(1, rows.getInt(3), query);
            assertEquals(players, rows.getInt(4), query);
        }
    }
}
