package org.gms.service;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.FlameTrade;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ItemFactory;
import org.gms.client.inventory.manipulator.KarmaManipulator;
import org.gms.config.GameConfig;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.net.packet.Packet;
import org.gms.net.server.channel.handlers.AuctionHandler;
import org.gms.provider.DataProvider;
import org.gms.provider.DataProviderFactory;
import org.gms.server.ItemInformationProvider;
import org.gms.util.DatabaseConnection;
import org.gms.util.Pair;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * 只在私有临时 MySQL 中运行。每个连接均由测试独立创建。切勿指定游戏服的端口或数据目录。
 * 真实请求解码、交易服务、事务内背包投影和持久化、领取与回包。角色登录和角色表用内存会话
 * 及单列钱包替代，不启动 Spring、游戏服或客户端。模拟断线分别发生在提交前、提交后内存更新前。
 */
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
@EnabledIfEnvironmentVariable(named = "BD_AUCTION_MYSQL_DATADIR", matches = ".+")
class AuctionScratchMysqlTest {
    private static final int ITEM = 4000000, SWORD = 1302248;
    private static final long INITIAL = 9_000_000_000L, UNIT = 1_000_000_001L, FEE = 2000;
    private final AuctionHandler handler = new AuctionHandler();
    private UnpooledDataSource ds;

    @Test
    void multiBuyerLifecycle() throws Exception {
        Path folder = Path.of(System.getenv("BD_AUCTION_MYSQL_DATADIR")).toRealPath();
        assertEquals("auction-scratch-mysql", folder.getParent().getFileName().toString());
        assertEquals("data", folder.getFileName().toString());
        String url = "jdbc:mysql://127.0.0.1:" + System.getenv("BD_SCRATCH_MYSQL_PORT") + "/";
        var root = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url, "root", System.getenv("BD_SCRATCH_MYSQL_PASSWORD"));
        String schema = "bd_auction_test_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = root.getConnection(); var sql = connection.createStatement()) {
            try (var check = sql.executeQuery("SELECT @@datadir")) {
                assertTrue(check.next());
                assertTrue(Files.isSameFile(folder, Path.of(check.getString(1))));
            }
            sql.execute("CREATE DATABASE " + schema + " CHARACTER SET utf8mb4");
            try {
                ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", url + schema, "root", System.getenv("BD_SCRATCH_MYSQL_PASSWORD"));
                install();
                isolated(() -> {
                    partialRace();
                    reconnect();
                    returnAndRelist();
                    equipment();
                    capacityAndQuote();
                    dupeClaims();
                    cancelledWhileBuying();
                    return null;
                });
            } finally {
                sql.execute("DROP DATABASE " + schema);
            }
        }
    }

    private void install() throws SQLException {
        try (var con = ds.getConnection(); var st = con.createStatement()) {
            for (String file : List.of(
                    "V1.0.17__create_inventory.sql", "V1.11.7__add_inventoryequipment_potential.sql",
                    "V1.11.15__add_inventoryequipment_spark_soul_starforce.sql", "V1.11.25__fusion_anvil.sql",
                    "V1.11.28__add_bonus_potential3.sql", "V1.11.29__auction.sql",
                    "V1.11.30__add_equip_limitbreak.sql", "V1.11.35__nirvana_flame.sql",
                    "V1.11.42__arcane_force_equip_columns.sql", "V1.11.83__enhance_starforce_potential_meta.sql",
                    "V1.11.85__soul_weapon_columns.sql")) {
                ScriptUtils.executeSqlScript(con, new ClassPathResource("db/migration/" + file));
            }
            // 新旧分支的装备持久化使用不同表集。仅对当前构建已带的实例表脚本补建测试结构。
            var identity = new ClassPathResource("db/migration/V1.12.109__equipment_instance.sql");
            if (identity.exists()) ScriptUtils.executeSqlScript(con, identity);
            var listings = new ClassPathResource("db/migration/V1.12.110__equipment_listing.sql");
            if (listings.exists()) ScriptUtils.executeSqlScript(con, listings);
            ScriptUtils.executeSqlScript(con, new ClassPathResource("db/migration/V1.12.111__item_container_version.sql"));
            st.execute("CREATE TABLE scratch_wallet(cid INT PRIMARY KEY, meso BIGINT NOT NULL) ENGINE=InnoDB");
            st.execute("ALTER TABLE auctionitems AUTO_INCREMENT=5000000000");
        }
    }

    /** Mockito 静态替换按线程生效，每个竞买线程单独创建。 */
    private <T> T isolated(Callable<T> work) throws Exception {
        try (var db = mockStatic(DatabaseConnection.class);
             var config = mockStatic(GameConfig.class);
             var providers = mockStatic(DataProviderFactory.class)) {
            db.when(DatabaseConnection::getConnection).thenAnswer(inv -> ds.getConnection());
            var blank = mock(DataProvider.class);
            providers.when(() -> DataProviderFactory.getDataProvider(any())).thenReturn(blank);
            try (var items = mockStatic(ItemInformationProvider.class)) {
                var info = mock(ItemInformationProvider.class);
                when(info.itemExists(anyInt())).thenReturn(true);
                when(info.getSlotMax(any(), anyInt())).thenReturn((short) 100);
                items.when(ItemInformationProvider::getInstance).thenReturn(info);
                return work.call();
            }
        }
    }

    private long scalar(String query) throws SQLException {
        try (var con = ds.getConnection(); var st = con.createStatement(); var rs = st.executeQuery(query)) {
            assertTrue(rs.next(), query);
            return rs.getLong(1);
        }
    }

    private enum Failure { NONE, BEFORE, AFTER }

    private final class Player {
        final int id;
        final Client client = mock(Client.class);
        final Character role = mock(Character.class);
        final EnumMap<InventoryType, Inventory> bags = new EnumMap<>(InventoryType.class);
        long balance;
        int serial;
        int result;
        Failure fail = Failure.NONE;
        boolean disconnected;
        CyclicBarrier onCommit;

        Player(int id, Item... initial) throws Exception {
            this.id = id;
            when(client.getPlayer()).thenReturn(role);
            when(client.tryacquireClient()).thenReturn(true);
            when(role.getClient()).thenReturn(client);
            when(role.getId()).thenReturn(id);
            when(role.getAccountId()).thenReturn(id + 100);
            when(role.getName()).thenReturn("buyer" + id);
            when(role.isAlive()).thenReturn(true);
            when(role.getMeso()).thenAnswer(inv -> balance);
            when(role.canHoldMeso(anyLong())).thenAnswer(inv -> (long) inv.getArgument(0) <= Long.MAX_VALUE - balance);
            when(role.requiresMerchantReload()).thenAnswer(inv -> disconnected);
            when(role.saveAuction(any())).thenAnswer(inv -> save(inv.getArgument(0)));
            when(role.getInventory(any())).thenAnswer(inv -> bags.get((InventoryType) inv.getArgument(0)));
            doAnswer(inv -> {
                var packet = (Packet) inv.getArgument(0);
                var bytes = ByteBuffer.wrap(packet.getBytes()).order(ByteOrder.LITTLE_ENDIAN);
                if (Short.toUnsignedInt(bytes.getShort()) == SendOpcode.AUCTION_MESSAGE.getValue()) {
                    bytes.getInt();
                    result = bytes.getInt();
                    bytes.getLong();
                    assertEquals(FEE, bytes.getLong());
                    assertFalse(bytes.hasRemaining());
                }
                return null;
            }).when(client).sendPacket(any());
            for (InventoryType type : List.of(InventoryType.ETC, InventoryType.EQUIP, InventoryType.EQUIPPED, InventoryType.USE))
                bags.put(type, new Inventory(role, type, (short) 10));
            try (var con = ds.getConnection(); var st = con.createStatement()) {
                int fresh = st.executeUpdate("INSERT IGNORE INTO scratch_wallet VALUES (" + id + "," + INITIAL + ")");
                if (fresh == 1) {
                    for (Item item : initial) bags.get(item.getInventoryType()).addItemAt(item.getPosition(), item);
                    ItemFactory.INVENTORY.saveItems(snapshot(), id, con, bags.get(InventoryType.EQUIP).storeVersion(), null);
                } else {
                    assertEquals(0, initial.length);
                    for (var pair : ItemFactory.INVENTORY.loadItems(id, false, bags.get(InventoryType.EQUIP).storeVersion())) {
                        var item = pair.getLeft();
                        bags.get(pair.getRight()).addItemAt(item.getPosition(), item);
                    }
                }
            }
            balance = wallet();
            assertEquals(0, request(Unpooled.buffer().writeIntLE(0)));
        }

        long wallet() throws SQLException { return scalar("SELECT meso FROM scratch_wallet WHERE cid=" + id); }

        List<Pair<Item, InventoryType>> snapshot() {
            List<Pair<Item, InventoryType>> saved = new ArrayList<>();
            for (var bag : bags.values()) for (Item item : bag.list()) saved.add(new Pair<>(item, bag.getType()));
            return saved;
        }

        int count() {
            return snapshot().stream().mapToInt(pair -> pair.getLeft().getQuantity()).sum();
        }

        boolean save(AuctionSettlement tx) throws Exception {
            assertTrue(Thread.holdsLock(role));
            assertTrue(tx.matches(role));
            var items = snapshot();
            assertTrue(tx.project(items));
            try (Connection con = ds.getConnection(); var txn = new CharacterDataStore.SaveTransaction(con)) {
                try (var st = con.prepareStatement("UPDATE scratch_wallet SET meso=? WHERE cid=? AND meso=?")) {
                    st.setLong(1, tx.nextBalance());
                    st.setInt(2, id);
                    st.setLong(3, balance);
                    assertEquals(1, st.executeUpdate());
                    if (onCommit != null) {
                        var barrier = onCommit;
                        onCommit = null;
                        barrier.await(15, TimeUnit.SECONDS);
                    }
                    ItemFactory.INVENTORY.saveItems(items, id, con, bags.get(InventoryType.EQUIP).storeVersion(), txn.versions());
                    tx.write(con, role);
                    if (fail == Failure.BEFORE) {
                        disconnected = true;
                        return false;
                    }
                    txn.commit();
                } catch (SQLException changed) {
                    if (!"auction snapshot changed".equals(changed.getMessage())) throw new AssertionError(changed);
                    return false;
                }
            }
            if (fail == Failure.AFTER) {
                disconnected = true;
                return false;
            }
            assertTrue(tx.complete(role));
            balance = tx.nextBalance();
            return true;
        }

        int request(ByteBuf body) {
            result = -1;
            try {
                handler.handlePacket(new ByteBufInPacket(body), client);
                assertNotEquals(-1, result, "missing reply");
                return result;
            } finally {
                body.release();
            }
        }

        ByteBuf header(int mode) {
            return Unpooled.buffer().writeIntLE(mode).writeIntLE(++serial);
        }

        long list(int item, int count, long price) throws SQLException {
            ByteBuf body = header(10).writeIntLE(0).writeIntLE(item).writeIntLE(count)
                    .writeLongLE(price).writeIntLE(24).writeByte(item / 1000000)
                    .writeShortLE(1).writeShortLE(0).writeIntLE(0).writeLongLE(FEE);
            assertEquals(0, request(body));
            long lot = scalar("SELECT MAX(inventoryitemid) FROM auctionitems WHERE status=0 AND characterid=" + id);
            assertTrue(lot >= 5_000_000_000L);
            return lot;
        }
        int buy(long lot, long price) { return request(header(20).writeLongLE(lot).writeLongLE(price)); }
        int partial(long lot, int count) {
            return request(header(21).writeLongLE(lot).writeIntLE(count).writeLongLE(UNIT));
        }
        int act(long lot, int mode) { return request(header(mode).writeLongLE(lot)); }
    }

    private List<Integer> race(Player a, Callable<Integer> first, Player b, Callable<Integer> second) throws Exception {
        return race(a, first, b, second, false);
    }

    private List<Integer> race(Player a, Callable<Integer> first, Player b, Callable<Integer> second,
                               boolean oppositeClaims) throws Exception {
        var barrier = new CyclicBarrier(2);
        a.onCommit = b.onCommit = barrier;
        try (var pool = Executors.newFixedThreadPool(2)) {
            var one = pool.submit(() -> isolated(first));
            var two = pool.submit(() -> isolated(second));
            var out = List.of(one.get(35, TimeUnit.SECONDS), two.get(35, TimeUnit.SECONDS));
            assertNull(a.onCommit);
            assertNull(b.onCommit);
            if (oppositeClaims) assertEquals(List.of(0, 0), out);
            else assertTrue(out.contains(0) && out.contains(102), out.toString());
            return out;
        }
    }

    private void settle(long lot, Player seller, Player buyer) throws Exception {
        race(seller, () -> seller.act(lot, 30), buyer, () -> buyer.act(lot, 31), true);
        var settled = AuctionService.findByInventoryId(lot);
        assertTrue(settled.getSellReceiveTime() > 0);
        assertTrue(settled.getBuyReceiveTime() > 0);
        assertEquals(102, seller.act(lot, 30));
        assertEquals(102, buyer.act(lot, 31));
        assertTrue(AuctionService.loadComplete(seller.id + 100).stream().noneMatch(row -> row.getInventoryItemId() == lot));
        assertTrue(AuctionService.loadComplete(buyer.id + 100).stream().noneMatch(row -> row.getInventoryItemId() == lot));
        assertEquals(seller.balance, seller.wallet());
        assertEquals(buyer.balance, buyer.wallet());
    }

    private void partialRace() throws Exception {
        Player seller = new Player(1, new Item(ITEM, (short) 1, (short) 10));
        Player a = new Player(2), b = new Player(3);
        long lot = seller.list(ITEM, 8, UNIT);
        assertEquals(2, seller.count());
        assertEquals(INITIAL - FEE, seller.balance);
        assertEquals(109, seller.buy(lot, 8 * UNIT));
        assertEquals(102, a.buy(lot, UNIT));
        var results = race(a, () -> a.partial(lot, 5), b, () -> b.partial(lot, 5));
        Player first = results.getFirst() == 0 ? a : b;
        Player other = first == a ? b : a;
        assertEquals(3, AuctionService.findByInventoryId(lot).getQuantity());
        assertEquals(INITIAL - 5 * UNIT, first.wallet());
        assertEquals(INITIAL, other.wallet());
        long child = scalar("SELECT inventoryitemid FROM auctionitems WHERE status=2 AND characterid=1");
        assertNotEquals(lot, child);
        assertEquals(102, first.request(Unpooled.buffer().writeIntLE(21).writeIntLE(first.serial)
                .writeLongLE(lot).writeIntLE(1).writeLongLE(UNIT)));
        assertEquals(102, other.act(child, 31));
        assertEquals(0, other.buy(lot, 3 * UNIT));
        assertEquals(102, seller.act(lot, 12));
        settle(child, seller, first);
        assertEquals(INITIAL - FEE + 4_750_000_004L, seller.balance);
        settle(lot, seller, other);
        assertEquals(INITIAL + 7_600_000_006L, seller.balance);
        assertEquals(10, seller.count() + first.count() + other.count());
        assertEquals(5, new Player(first.id).count());
        assertEquals(3, new Player(other.id).count());
        assertEquals(2, new Player(seller.id).count());
        assertEquals(3 * INITIAL - 400_000_002L, seller.wallet() + a.wallet() + b.wallet());
        assertEquals(2, AuctionService.loadQuotes().size());
    }

    private void reconnect() throws Exception {
        Player seller = new Player(4, new Item(ITEM, (short) 1, (short) 1));
        Player buyer = new Player(5);
        long id = seller.list(ITEM, 1, UNIT);
        buyer.fail = Failure.BEFORE;
        assertEquals(102, buyer.buy(id, UNIT));
        verify(buyer.client).disconnect(false, false);
        assertEquals(INITIAL, buyer.wallet());
        assertEquals(0, AuctionService.findByInventoryId(id).getStatus());
        buyer = new Player(5);
        buyer.fail = Failure.AFTER;
        assertEquals(102, buyer.buy(id, UNIT));
        verify(buyer.client).disconnect(false, false);
        assertEquals(INITIAL - UNIT, buyer.wallet());
        buyer = new Player(5);
        assertEquals(102, buyer.buy(id, UNIT));
        assertEquals(INITIAL - UNIT, buyer.balance);
        buyer.fail = Failure.AFTER;
        assertEquals(102, buyer.act(id, 31));
        verify(buyer.client).disconnect(false, false);
        buyer = new Player(5);
        assertEquals(1, buyer.count());
        assertEquals(102, buyer.act(id, 31));
        seller.fail = Failure.BEFORE;
        assertEquals(102, seller.act(id, 30));
        assertEquals(INITIAL - FEE, seller.wallet());
        seller = new Player(4);
        assertEquals(0, seller.act(id, 30));
        assertEquals(INITIAL + 950_000_000L, seller.wallet());
    }

    private void returnAndRelist() throws Exception {
        Player seller = new Player(6, new Item(ITEM, (short) 1, (short) 4));
        Player buyer = new Player(7);
        long lot = seller.list(ITEM, 4, UNIT);
        assertEquals(102, buyer.act(lot, 12));
        assertEquals(0, seller.act(lot, 12));
        assertEquals(102, buyer.buy(lot, 4 * UNIT));
        assertEquals(0, seller.act(lot, 11));
        assertEquals(102, seller.act(lot, 31));
        assertEquals(102, seller.act(lot, 11));
        assertEquals(INITIAL - FEE, seller.wallet());
        long fresh = AuctionService.loadSellingByAccount(106).getFirst().getInventoryItemId();
        assertNotEquals(lot, fresh);
        try (var con = ds.getConnection(); var st = con.createStatement()) {
            assertEquals(1, st.executeUpdate("UPDATE auctionitems SET expiredate=1 WHERE inventoryitemid=" + fresh));
        }
        assertEquals(102, buyer.buy(fresh, 4 * UNIT));
        assertEquals(4, AuctionService.loadComplete(106).getFirst().getStatus());
        assertEquals(0, seller.act(fresh, 31));
        assertEquals(102, seller.act(fresh, 31));
        assertEquals(INITIAL, seller.wallet());
        assertEquals(4, new Player(6).count());
    }

    private void equipment() throws Exception {
        Equip sword = new Equip(SWORD, (short) 1);
        sword.setPotential1(40501);
        sword.setBonusPotential3(60800);
        sword.setSoulEnchanter(2590004);
        sword.setSoulOption(32001);
        sword.setSoulSkill(80001234);
        sword.setSoul(325);
        sword.setStarForce(12);
        sword.setAnvilItemId(1302001);
        sword.setLimitBreak(9_000_000_000L);
        sword.setAddLimitPoint(8_000_000_000L);
        sword.getNirvanaFlame().setNwatk((short) 88);
        FlameTrade.onFlame(sword, false);
        assertTrue(FlameTrade.bindOnEquip(sword));
        assertTrue(FlameTrade.cut(sword));
        Player seller = new Player(8, sword);
        Player a = new Player(9), b = new Player(10);
        long id = seller.list(SWORD, 1, UNIT);
        var codes = race(a, () -> a.buy(id, UNIT), b, () -> b.buy(id, UNIT));
        Player winner = codes.getFirst() == 0 ? a : b;
        Player loser = winner == a ? b : a;
        assertEquals(INITIAL, loser.wallet());
        assertEquals(INITIAL - UNIT, winner.wallet());
        assertEquals(102, loser.act(id, 31));
        settle(id, seller, winner);
        var item = new Player(winner.id).bags.get(InventoryType.EQUIP).getItem((short) 1);
        var restored = assertInstanceOf(Equip.class, item);
        assertEquals(40501, restored.getPotential1());
        assertEquals(60800, restored.getBonusPotential3());
        assertEquals(2590004, restored.getSoulEnchanter());
        assertEquals(32001, restored.getSoulOption());
        assertEquals(80001234, restored.getSoulSkill());
        assertEquals(325, restored.getSoul());
        assertEquals(12, restored.getStarForce());
        assertEquals(1302001, restored.getAnvilItemId());
        assertEquals(9_000_000_000L, restored.getLimitBreak());
        assertEquals(8_000_000_000L, restored.getAddLimitPoint());
        assertEquals(88, restored.getNirvanaFlame().getNwatk());
        assertEquals(9, FlameTrade.remaining(restored));
        assertFalse(KarmaManipulator.hasKarmaFlag(restored));
        assertFalse(FlameTrade.transferable(restored));
        assertEquals(0, new Player(seller.id).count());
        assertEquals(0, new Player(loser.id).count());
    }

    private void cancelledWhileBuying() throws Exception {
        Player seller = new Player(17, new Item(ITEM, (short) 1, (short) 10));
        Player buyer = new Player(18);
        long id = seller.list(ITEM, 10, UNIT);
        assertEquals(106, buyer.buy(id, 10 * UNIT));
        assertEquals(INITIAL, buyer.wallet());
        // 买家已经用原价提交付款，卖家恰好先撤单。买家事务中钱包写入必须随订单冲突回滚。
        var ready = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        buyer.onCommit = new CyclicBarrier(1, () -> {
            ready.countDown();
            try {
                assertTrue(release.await(20, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
        });
        try (var executor = Executors.newSingleThreadExecutor()) {
            var payment = executor.submit(() -> isolated(() -> buyer.partial(id, 5)));
            try {
                assertTrue(ready.await(20, TimeUnit.SECONDS));
                assertEquals(0, seller.act(id, 12));
            } finally {
                release.countDown();
            }
            assertEquals(102, payment.get(20, TimeUnit.SECONDS));
        }
        assertEquals(INITIAL, buyer.wallet());
        assertEquals(0, seller.act(id, 31));
        assertEquals(10, new Player(17).count());
        assertEquals(INITIAL, seller.wallet());
        assertEquals(0, new Player(18).count());
    }

    private void dupeClaims() throws Exception {
        Player seller = new Player(13, new Item(ITEM, (short) 1, (short) 1));
        Player buyer = new Player(14);
        Player otherSeller = new Player(15), otherBuyer = new Player(16);
        when(otherSeller.role.getAccountId()).thenReturn(113);
        when(otherBuyer.role.getAccountId()).thenReturn(114);
        long id = seller.list(ITEM, 1, UNIT);
        assertEquals(0, buyer.buy(id, UNIT));
        race(buyer, () -> buyer.act(id, 31), otherBuyer, () -> otherBuyer.act(id, 31));
        race(seller, () -> seller.act(id, 30), otherSeller, () -> otherSeller.act(id, 30));
        assertEquals(1, new Player(14).count() + new Player(16).count());
        assertEquals(2 * INITIAL + 950_000_000L, seller.wallet() + otherSeller.wallet());
        assertEquals(2 * INITIAL - UNIT, buyer.wallet() + otherBuyer.wallet());
        assertEquals(28, AuctionService.findByInventoryId(id).getStatus());
    }

    private void capacityAndQuote() throws Exception {
        Player seller = new Player(11, new Item(ITEM, (short) 1, (short) 2));
        ByteBuf changedFee = seller.header(10).writeIntLE(0).writeIntLE(ITEM).writeIntLE(2)
                .writeLongLE(UNIT).writeIntLE(24).writeByte(4).writeShortLE(1)
                .writeShortLE(0).writeIntLE(0).writeLongLE(FEE - 1);
        assertEquals(102, seller.request(changedFee));
        assertEquals(2, seller.count());
        assertEquals(INITIAL, seller.wallet());
        long lot = seller.list(ITEM, 2, UNIT);
        Item[] full = new Item[10];
        for (short slot = 1; slot <= 10; ++slot)
            full[slot - 1] = new Item(4000001, slot, (short) 100);
        Player buyer = new Player(12, full);
        assertEquals(0, buyer.buy(lot, 2 * UNIT));
        assertEquals(116, buyer.act(lot, 31));
        assertEquals(2, AuctionService.findByInventoryId(lot).getStatus());
        assertEquals(INITIAL - 2 * UNIT, buyer.wallet());
        assertEquals(0, seller.act(lot, 30));
        assertEquals(116, buyer.act(lot, 31));
        assertEquals(18, AuctionService.findByInventoryId(lot).getStatus());
        buyer.bags.get(InventoryType.ETC).removeItem((short) 4, (short) 100, false);
        assertEquals(0, buyer.act(lot, 31));
        assertEquals(102, buyer.act(lot, 31));
        var saved = new Player(12).bags.get(InventoryType.ETC).getItem((short) 4);
        assertEquals(ITEM, saved.getItemId());
        assertEquals(2, saved.getQuantity());
        assertEquals(27, AuctionService.findByInventoryId(lot).getStatus());
    }
}
