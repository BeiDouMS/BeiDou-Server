package org.gms.service;

import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ItemFactory;
import org.gms.config.GameConfig;
import org.gms.constants.inventory.ItemConstants;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.entity.CharacterSaveData;
import org.gms.dao.mapper.CharacterSaveMapper;
import org.gms.dao.mapper.MtsPurchaseMapper.Offer;
import org.gms.dao.model.StoreRow;
import org.gms.net.server.coordinator.session.SessionCoordinator;
import org.gms.provider.DataProvider;
import org.gms.provider.DataProviderFactory;
import org.gms.server.CashShop;
import org.gms.server.ItemInformationProvider;
import org.gms.service.MtsPurchaseStore.Order;
import org.gms.service.MtsPurchaseStore.View;
import org.gms.service.persistence.MTSDataService;
import org.gms.support.OfflineGameContext;
import org.gms.util.DatabaseConnection;
import org.gms.util.Pair;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Map;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.gms.service.MtsPurchaseStore.Status.COMMITTED;
import static org.gms.service.MtsPurchaseStore.Status.REJECTED;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * 仅使用一次性隔离库。测试替代角色在线会话和存档中与市场无关的部分，
 * 实际运行钱包 Mapper、背包/装备存储、市场 MyBatis 语句、行锁、版本及事务。
 */
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PASSWORD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_DATADIR", matches = ".+")
@ExtendWith(OfflineGameContext.class)
class MtsInventoryScratchMysqlTest {
    private static final int ITEM = 4000000;
    private UnpooledDataSource ds;
    private final Map<Integer, Client> online = new ConcurrentHashMap<>();

    @Test
    void marketListingsShareOneCommitWithInventoryAndWallet() throws Exception {
        int port = Integer.parseInt(System.getenv("BD_SCRATCH_MYSQL_PORT"));
        assertTrue(port >= 1024 && port <= 65535 && port != 3306 && port != 33060);
        var path = Path.of(System.getenv("BD_SCRATCH_MYSQL_DATADIR"));
        assertTrue(path.isAbsolute());
        var real = path.toRealPath();
        var temp = Path.of(System.getProperty("java.io.tmpdir")).toRealPath();
        boolean scratch = !real.equals(temp) && real.startsWith(temp);
        for (Path part : real) scratch |= "_xy_test_temp".equalsIgnoreCase(part.toString());
        assertTrue(Files.isDirectory(real) && scratch);
        String url = "jdbc:mysql://127.0.0.1:" + port + "/";
        String options = "?connectTimeout=5000&socketTimeout=15000&rewriteBatchedStatements=true";
        String schema = "bd_mts_inventory_" + UUID.randomUUID().toString().replace("-", "");
        var root = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url + options,
                "root", System.getenv("BD_SCRATCH_MYSQL_PASSWORD"));
        try (var control = root.getConnection(); var sql = control.createStatement()) {
            try (var rows = sql.executeQuery("SELECT @@datadir,@@port,@@bind_address,VERSION()")) {
                assertTrue(rows.next());
                assertTrue(Files.isSameFile(real, Path.of(rows.getString(1))));
                assertEquals(port, rows.getInt(2));
                assertEquals("127.0.0.1", rows.getString(3));
                assertTrue(rows.getString(4).startsWith("8."));
            }
            sql.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
            try (AutoCloseable cleanup = () -> sql.execute("DROP DATABASE " + schema)) {
                ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url + schema + options,
                        "root", System.getenv("BD_SCRATCH_MYSQL_PASSWORD"));
                try (var con = ds.getConnection()) {
                    CharacterSaveScratchMysqlTest.setup(con);
                    for (String file : List.of("V1.0.0__create_accounts", "V1.0.24__create_mts",
                            "V1.12.112__mts_settlement", "V1.12.109__equipment_instance",
                            "V1.12.110__equipment_listing",
                            "V1.12.118__android_appearance", "V1.12.119__android_listing_appearance", "V1.12.111__item_container_version")) {
                        ScriptUtils.executeSqlScript(con, new ClassPathResource("db/migration/" + file + ".sql"));
                    }
                }
                isolated(() -> {
                    saleWithdrawalAndRetry();
                    purchasedDelivery();
                    protectedStacksAndVersions();
                    terminalFailures();
                    concurrentClaim();
                    purchaseVersusCancellation();
                    return null;
                });
            }
        }
    }

    private <T> T isolated(Callable<T> action) throws Exception {
        try (var db = mockStatic(DatabaseConnection.class);
             var directory = mockStatic(SessionCoordinator.class);
             var config = mockStatic(GameConfig.class);
             var providers = mockStatic(DataProviderFactory.class)) {
            db.when(DatabaseConnection::getConnection).thenAnswer(call -> ds.getConnection());
            var sessions = mock(SessionCoordinator.class);
            when(sessions.onlineClient(anyInt())).thenAnswer(call -> online.get((int) call.getArgument(0)));
            directory.when(SessionCoordinator::getInstance).thenReturn(sessions);
            var blank = mock(DataProvider.class);
            providers.when(() -> DataProviderFactory.getDataProvider(any())).thenReturn(blank);
            try (var items = mockStatic(ItemInformationProvider.class)) {
                var info = mock(ItemInformationProvider.class);
                when(info.itemExists(anyInt())).thenReturn(true);
                when(info.getSlotMax(any(), anyInt())).thenReturn((short) 100);
                items.when(ItemInformationProvider::getInstance).thenReturn(info);
                return action.call();
            }
        }
    }

    private void execute(String statement) throws SQLException {
        try (var con = ds.getConnection(); var sql = con.createStatement()) {
            sql.executeUpdate(statement);
        }
    }

    private int scalar(String statement) throws SQLException {
        try (var con = ds.getConnection(); var sql = con.createStatement(); var rows = sql.executeQuery(statement)) {
            assertTrue(rows.next());
            return rows.getInt(1);
        }
    }

    private enum Failure { NONE, ROLLBACK, LOST_ACK, STALE_PROJECTION }

    private final class Player {
        final Client client = mock(Client.class);
        final Character chr = mock(Character.class);
        final CharacterSaveData row = new CharacterSaveData();
        final EnumMap<InventoryType, Inventory> bags = new EnumMap<>(InventoryType.class);
        final int id;
        final int account;
        final Inventory bag;
        final ItemContainerVersion version;
        long balance = 10000;
        boolean frozen;
        Failure failure = Failure.NONE;
        SQLException conflict;

        Player(int account, int count) throws SQLException {
            this.account = account;
            String name = "actor" + account;
            row.setName(name);
            row.setAccountId(account);
            row.setSp("1,2");
            row.setLevel(20);
            row.setIntelligence(41);
            row.setDataString("mts");
            row.setLastExpGainTime(new Timestamp(1700000000000L));
            row.setLimitBreak(300000L);
            row.setMeso(balance);
            execute("INSERT INTO accounts (id,name,loggedin,nxPrepaid) VALUES ("
                    + account + ",'" + name + "',2,5000)");
            try (var con = ds.getConnection()) {
                assertEquals(1, (int) BorrowedMapper.call(con, CharacterSaveMapper.class, m -> m.insertCharacter(row)));
            }
            id = row.getId();
            for (var tab : InventoryType.values()) bags.put(tab, new Inventory(chr, tab, (short) 4));
            bag = bags.get(InventoryType.ETC);
            version = bags.get(InventoryType.EQUIP).storeVersion();
            if (count != 0) bag.addItemAt((short) 1, new Item(ITEM, (short) 1, (short) count));
            var shop = mock(CashShop.class);
            when(shop.isMts()).thenReturn(true);
            when(client.getPlayer()).thenReturn(chr);
            when(client.isSessionActive()).thenReturn(true);
            when(client.isLoggedIn()).thenReturn(true);
            when(client.getAccID()).thenReturn(account);
            when(chr.getCashShop()).thenReturn(shop);
            when(chr.getName()).thenReturn(name);
            when(chr.getId()).thenReturn(id);
            when(chr.getAccountId()).thenReturn(account);
            when(chr.getClient()).thenReturn(client);
            when(chr.isLoggedIn()).thenReturn(true);
            when(chr.getMeso()).thenAnswer(call -> balance);
            when(chr.getInventory(any())).thenAnswer(call -> bags.get((InventoryType) call.getArgument(0)));
            when(chr.readyForSlotPurchase()).thenAnswer(call -> Thread.holdsLock(chr) && !frozen);
            when(chr.requiresMerchantReload()).thenAnswer(call -> frozen);
            when(chr.saveInventory(any())).thenAnswer(call -> save(call.getArgument(0)));
            online.put(account, client);
            persist();
        }

        ArrayList<Pair<Item, InventoryType>> inventory() {
            var saved = new ArrayList<Pair<Item, InventoryType>>();
            for (var b : bags.values()) {
                for (Item item : b.list()) saved.add(new Pair<>(item, b.getType()));
            }
            return saved;
        }

        void persist() throws SQLException {
            try (var con = ds.getConnection()) {
                ItemFactory.INVENTORY.saveItems(inventory(), id, con, version, new ItemContainerVersion.Batch());
            }
        }

        // 与 Character.saveInventory 相同的提交顺序。省去无关的地图、好友和任务写入。
        boolean save(InventorySettlement tx) {
            assertTrue(Thread.holdsLock(chr));
            try (var con = ds.getConnection(); var txn = new CharacterDataStore.SaveTransaction(con)) {
                row.setMeso(tx.nextBalance());
                assertEquals(1, (int) BorrowedMapper.call(con, CharacterSaveMapper.class, m -> m.updateCharacter(row)));
                var saved = inventory();
                tx.beforeSave(con);
                if (!tx.project(saved)) return false;
                ItemFactory.INVENTORY.saveItems(saved, id, con, version, txn.versions());
                tx.write(con, chr);
                if (failure == Failure.ROLLBACK) return false;
                frozen = true;
                txn.commit();
                if (failure == Failure.LOST_ACK) return false;
                if (failure == Failure.STALE_PROJECTION) online.remove(account);
                if (!tx.complete(chr)) return false;
                balance = tx.nextBalance();
                frozen = false;
                return true;
            } catch (SQLException rejected) {
                conflict = rejected;
                return false;
            }
        }

        int wallet() throws SQLException {
            return scalar("SELECT meso FROM characters WHERE id=" + id);
        }

        int quantity() throws SQLException {
            return scalar("SELECT COALESCE(SUM(quantity),0) FROM inventoryitems WHERE type=1 AND characterid="
                    + id + " AND itemid=" + ITEM);
        }

        int sell(int original, int count) {
            return MtsInventorySettlement.list(client, ITEM, 1, original, count, 1001);
        }

        boolean cancel(int listing) throws SQLException {
            return MtsInventorySettlement.changeListing(client, listing, true);
        }

        StoreRow preview(int listing) throws SQLException {
            try (var store = MTSDataService.open()) {
                return store.transfer(id, listing, false);
            }
        }

        MtsInventorySettlement.Delivery claim(StoreRow row) throws SQLException {
            return MtsInventorySettlement.claim(client, row);
        }

        MtsPurchaseStore.Status buy(Player seller, int listing, int count, boolean cart) {
            var order = new Order(account, new View(id, 5000, 0), seller.account, new View(seller.id, 5000, 0),
                    new Offer(listing, seller.id, ITEM, count, 1001), cart);
            return MtsPurchaseStore.settle(ds::getConnection, order, () -> true).status();
        }
    }

    private void saleWithdrawalAndRetry() throws Exception {
        var seller = new Player(101, 20);
        Item source = seller.bag.getItem((short) 1);
        source.setOwner("artist");
        source.setGiftFrom("sender");
        source.setFlag(ItemConstants.KARMA_USE);
        source.setExpiration(System.currentTimeMillis() + 86_400_000L);
        seller.persist();
        long version = seller.version.revision();
        seller.failure = Failure.ROLLBACK;
        assertEquals(0, seller.sell(20, 7));
        assertEquals(10000, seller.wallet());
        assertEquals(20, seller.quantity());
        assertEquals(20, source.getQuantity());
        assertEquals(version, seller.version.revision());
        assertEquals(0, scalar("SELECT COUNT(*) FROM mts_items"));

        seller.failure = Failure.NONE;
        int listing = seller.sell(20, 7);
        assertTrue(listing > 0, () -> String.valueOf(seller.conflict));
        assertEquals(5000, seller.wallet());
        assertEquals(5000L, seller.balance);
        assertEquals(13, seller.quantity());
        assertEquals(13, source.getQuantity());
        assertEquals(version + 1, seller.version.revision());
        assertEquals(0, seller.sell(20, 7));
        assertEquals(1, scalar("SELECT COUNT(*) FROM mts_items"));
        assertNull(seller.preview(listing));

        var other = new Player(102, 0);
        assertFalse(other.cancel(listing));
        assertTrue(MtsInventorySettlement.changeListing(other.client, listing, false));
        assertFalse(MtsInventorySettlement.changeListing(other.client, listing, false));
        assertTrue(seller.cancel(listing));
        assertFalse(seller.cancel(listing));
        assertEquals(0, scalar("SELECT COUNT(*) FROM mts_cart"));
        StoreRow pending = seller.preview(listing);
        assertNull(other.claim(pending));
        assertEquals(7, pending.getInt("quantity"));
        assertEquals("sender", pending.getString("giftFrom"));
        assertEquals("artist", pending.getString("owner"));
        assertEquals(source.getExpiration(), pending.getLong("expiration"));
        assertEquals(ItemConstants.KARMA_USE, pending.getInt("flag"));

        seller.failure = Failure.ROLLBACK;
        assertNull(seller.claim(pending));
        assertNotNull(seller.preview(listing));
        assertEquals(13, seller.quantity());
        assertEquals(13, source.getQuantity());
        seller.failure = Failure.NONE;
        execute("UPDATE mts_items SET flag=0 WHERE id=" + listing);
        assertNull(seller.claim(pending));
        assertEquals(13, seller.quantity());
        execute("UPDATE mts_items SET flag=" + ItemConstants.KARMA_USE + " WHERE id=" + listing);
        assertEquals(new MtsInventorySettlement.Delivery(7, (short) 1), seller.claim(pending));
        assertEquals(20, seller.quantity());
        assertEquals(20, source.getQuantity());
        assertEquals(ItemConstants.KARMA_USE, source.getFlag());
        assertEquals(5000, seller.wallet());
        assertNull(seller.claim(pending));
        assertNull(seller.preview(listing));
        assertEquals(20, seller.quantity());
    }

    private void purchasedDelivery() throws Exception {
        var seller = new Player(103, 25);
        var buyer = new Player(104, 0);
        Item source = seller.bag.getItem((short) 1);
        source.setFlag(ItemConstants.KARMA_USE);
        source.setGiftFrom("gift");
        source.setOwner("origin");
        source.setExpiration(System.currentTimeMillis() + 86_400_000L);
        seller.persist();
        int listing = seller.sell(25, 25);
        assertTrue(listing > 0);
        assertNull(seller.bag.getItem((short) 1));
        assertEquals(0, seller.quantity());
        assertTrue(MtsInventorySettlement.changeListing(buyer.client, listing, false));
        assertEquals(COMMITTED, buyer.buy(seller, listing, 25, true));
        assertFalse(seller.cancel(listing));
        assertNull(seller.preview(listing));
        assertEquals(6001, scalar("SELECT nxPrepaid FROM accounts WHERE id=103"));
        assertEquals(3799, scalar("SELECT nxPrepaid FROM accounts WHERE id=104"));
        assertEquals(1, scalar("SELECT COUNT(*) FROM mts_purchase_receipt WHERE listing_id=" + listing));
        execute("UPDATE mts_items SET quantity=26 WHERE id=" + listing);
        assertNull(buyer.claim(buyer.preview(listing)));
        execute("UPDATE mts_items SET quantity=25 WHERE id=" + listing);
        var pending = buyer.preview(listing);
        assertNull(seller.claim(pending));
        for (short i = 1; i <= 4; i++) buyer.bag.addItemAt(i, new Item(4_000_001, i, (short) 100));
        buyer.persist();
        assertNull(buyer.claim(pending));
        assertNotNull(buyer.preview(listing));
        buyer.bag.removeItem((short) 3); // 只减一个，格子仍然被不同模板占用。
        assertEquals(99, buyer.bag.getItem((short) 3).getQuantity());
        assertNull(buyer.claim(pending));
        buyer.bag.removeItem((short) 3, (short) 99, false);
        assertNull(buyer.bag.getItem((short) 3));
        assertEquals(new MtsInventorySettlement.Delivery(25, (short) 3), buyer.claim(pending));
        assertEquals(25, buyer.quantity());
        assertEquals(10000, buyer.wallet());
        Item received = buyer.bag.getItem((short) 3);
        assertEquals(ItemConstants.UNTRADEABLE, received.getFlag());
        assertEquals("gift", received.getGiftFrom());
        assertEquals("origin", received.getOwner());
        assertEquals(source.getExpiration(), received.getExpiration());
        assertNull(buyer.claim(pending));
        assertEquals(25, buyer.quantity());
        assertEquals(1, scalar("SELECT COUNT(*) FROM mts_purchase_receipt WHERE listing_id=" + listing));
    }

    private void protectedStacksAndVersions() throws Exception {
        var seller = new Player(105, 3);
        seller.bag.addItemAt((short) 2, new Item(ITEM, (short) 2, (short) 100));
        seller.persist();
        assertEquals(0, seller.sell(6, 6));
        assertEquals(0, seller.sell(3, 4));
        assertEquals(0, MtsInventorySettlement.list(seller.client, ITEM, 1, 3, 1, 109));
        Item source = seller.bag.getItem((short) 1);
        for (short flag : new short[]{ItemConstants.LOCK, ItemConstants.UNTRADEABLE, ItemConstants.SANDBOX}) {
            source.setFlag(flag);
            assertEquals(0, seller.sell(3, 1));
        }
        source.setFlag((short) 0);
        source.setExpiration(1);
        assertEquals(0, seller.sell(3, 1));
        source.setExpiration(-1);
        seller.balance = 4999;
        assertEquals(0, seller.sell(3, 1));
        seller.balance = 10000;
        online.remove(seller.account);
        assertEquals(0, seller.sell(3, 1));
        online.put(seller.account, seller.client);
        execute("UPDATE characters SET accountid=999 WHERE id=" + seller.id);
        assertEquals(0, seller.sell(3, 1));
        execute("UPDATE characters SET accountid=105 WHERE id=" + seller.id);
        execute("UPDATE bd_item_container_version SET revision=revision+1 WHERE store_type=1 AND store_owner=" + seller.id);
        seller.conflict = null;
        assertEquals(0, seller.sell(3, 1));
        assertNotNull(seller.conflict);
        assertEquals("40001", seller.conflict.getSQLState());
        assertEquals(103, seller.quantity());
        assertEquals(10000, seller.wallet());
        assertEquals(0, scalar("SELECT COUNT(*) FROM mts_items WHERE seller=" + seller.id));

        var full = new Player(106, 10);
        for (int i = 0; i < 10; i++) {
            execute("INSERT INTO mts_items (seller,itemid,type,quantity,price,sellername,sell_ends,giftFrom) VALUES ("
                    + full.id + ",4000000,4,1,1001,'actor106','2099-12-31','')");
        }
        assertEquals(0, full.sell(10, 1));
        assertEquals(10, full.quantity());
        assertEquals(10000, full.wallet());
    }

    private void terminalFailures() throws Exception {
        var seller = new Player(107, 9);
        seller.failure = Failure.LOST_ACK;
        assertEquals(0, seller.sell(9, 4));
        assertTrue(seller.frozen);
        assertEquals(5000, seller.wallet());
        assertEquals(5, seller.quantity());
        assertEquals(9, seller.bag.getItem((short) 1).getQuantity());
        assertEquals(0, seller.sell(9, 4));
        assertEquals(1, scalar("SELECT COUNT(*) FROM mts_items WHERE seller=" + seller.id));

        for (var failure : List.of(Failure.LOST_ACK, Failure.STALE_PROJECTION)) {
            var actor = new Player(108 + failure.ordinal(), 6);
            int id = actor.sell(6, 6);
            assertTrue(actor.cancel(id));
            var row = actor.preview(id);
            actor.failure = failure;
            assertNull(actor.claim(row));
            assertTrue(actor.frozen);
            assertNull(actor.preview(id));
            assertEquals(6, actor.quantity());
            assertNull(actor.bag.getItem((short) 1));
            assertNull(actor.claim(row));
            assertEquals(6, actor.quantity());
            assertEquals(5000, actor.wallet());
        }
    }

    private void concurrentClaim() throws Exception {
        var seller = new Player(120, 12);
        int listing = seller.sell(12, 12);
        assertTrue(seller.cancel(listing));
        var preview = seller.preview(listing);
        var barrier = new CyclicBarrier(2);
        Callable<Boolean> task = () -> isolated(() -> {
            barrier.await(10, TimeUnit.SECONDS);
            return seller.claim(preview) != null;
        });
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(task);
            var second = pool.submit(task);
            assertNotEquals(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
        }
        assertEquals(12, seller.quantity());
        assertEquals(12, seller.bag.getItem((short) 1).getQuantity());
        assertNull(seller.preview(listing));
    }

    private void purchaseVersusCancellation() throws Exception {
        var seller = new Player(130, 8);
        var buyer = new Player(131, 0);
        int listing = seller.sell(8, 8);
        var barrier = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var cancel = pool.submit(() -> isolated(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return seller.cancel(listing);
            }));
            var buy = pool.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return buyer.buy(seller, listing, 8, false);
            });
            boolean withdrawn = cancel.get(20, TimeUnit.SECONDS);
            assertEquals(withdrawn ? REJECTED : COMMITTED, buy.get(20, TimeUnit.SECONDS));
            var winner = withdrawn ? seller : buyer;
            var loser = withdrawn ? buyer : seller;
            assertNull(loser.preview(listing));
            assertNotNull(winner.claim(winner.preview(listing)));
            assertEquals(8, winner.quantity());
            assertEquals(0, loser.quantity());
            assertEquals(withdrawn ? 0 : 1,
                    scalar("SELECT COUNT(*) FROM mts_purchase_receipt WHERE listing_id=" + listing));
        }
    }
}
