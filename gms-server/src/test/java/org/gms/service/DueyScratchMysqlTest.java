package org.gms.service;

import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ItemFactory;
import org.gms.client.processor.npc.DueyProcessor;
import org.gms.config.GameConfig;
import org.gms.constants.id.ItemId;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.entity.CharacterSaveData;
import org.gms.dao.mapper.CharacterSaveMapper;
import org.gms.provider.DataProvider;
import org.gms.provider.DataProviderFactory;
import org.gms.server.ItemInformationProvider;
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
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.gms.service.DueySettlement.Result.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * 仅使用一次性隔离库。测试替代角色在线会话和存档中与快递无关的部分，
 * 实际运行钱包 Mapper、背包/装备存储、快递 MyBatis 语句、行锁、版本及事务。
 */
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PASSWORD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_DATADIR", matches = ".+")
@ExtendWith(OfflineGameContext.class)
class DueyScratchMysqlTest {
    private static final int ITEM = 4000000;
    private UnpooledDataSource ds;

    @Test
    void singleDeliveryAcrossClaimDiscardExpiryAndFailure() throws Exception {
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
        String schema = "bd_duey_test_" + UUID.randomUUID().toString().replace("-", "");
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
                    for (String file : List.of("V1.0.9__create_dueyi", "V1.12.109__equipment_instance",
                            "V1.12.110__equipment_listing",
                            "V1.12.118__android_appearance", "V1.12.119__android_listing_appearance", "V1.12.111__item_container_version")) {
                        ScriptUtils.executeSqlScript(con, new ClassPathResource("db/migration/" + file + ".sql"));
                    }
                }
                isolated(() -> {
                    rollbackAndRetry();
                    expiryAndDiscard();
                    race(false);
                    race(true);
                    equipmentAndUnknownCommit();
                    sending();
                    return null;
                });
            }
        }
    }

    private <T> T isolated(Callable<T> action) throws Exception {
        try (var db = mockStatic(DatabaseConnection.class);
             var config = mockStatic(GameConfig.class);
             var providers = mockStatic(DataProviderFactory.class)) {
            db.when(DatabaseConnection::getConnection).thenAnswer(call -> ds.getConnection());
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

    private int pending(int id) throws SQLException {
        return scalar("SELECT COUNT(*) FROM dueypackages WHERE PackageId=" + id);
    }

    private int contents(int id) throws SQLException {
        return scalar("SELECT COUNT(*) FROM inventoryitems WHERE type=9 AND characterid=" + id);
    }

    private int parcel(int receiver, Item item, long coins) throws SQLException {
        DueySettlement.issue(item, coins, "duey", receiver);
        return latest(receiver);
    }

    private int latest(int receiver) throws SQLException {
        return scalar("SELECT MAX(PackageId) FROM dueypackages WHERE ReceiverId=" + receiver);
    }

    private static Item stack(int count) {
        return new Item(ITEM, (short) 1, (short) count);
    }

    private enum Failure { NONE, BEFORE_COMMIT, LOST_ACK }

    private final class Actor {
        final Client client = mock(Client.class);
        final Character chr = mock(Character.class);
        final CharacterSaveData row = new CharacterSaveData();
        final EnumMap<InventoryType, Inventory> bags = new EnumMap<>(InventoryType.class);
        final ItemContainerVersion version = new ItemContainerVersion();
        final int id;
        long balance = 10000;
        boolean frozen;
        Failure failure = Failure.NONE;
        Runnable before;
        SQLException conflict;

        Actor(String name) throws Exception {
            this(name, null);
        }

        Actor(String name, CharacterSaveData existing) throws Exception {
            row.setName(name);
            row.setAccountId(11);
            row.setSp("1,2");
            row.setLevel(20);
            row.setIntelligence(41);
            row.setDataString("duey");
            row.setLastExpGainTime(new Timestamp(1700000000000L));
            row.setLimitBreak(300000L);
            row.setMeso(balance);
            if (existing == null) try (var con = ds.getConnection()) {
                BorrowedMapper.call(con, CharacterSaveMapper.class, m -> {
                    assertEquals(1, m.insertCharacter(row));
                    return null;
                });
            }
            if (existing != null) {
                row.setId(existing.getId());
                row.setName(existing.getName());
            }
            id = row.getId();
            for (var tab : InventoryType.values()) bags.put(tab, new Inventory(chr, tab, (short) 8));
            when(client.getPlayer()).thenReturn(chr);
            when(client.isSessionActive()).thenReturn(true);
            when(client.tryacquireClient()).thenReturn(true);
            when(chr.getName()).thenReturn(name);
            when(chr.getId()).thenReturn(id);
            when(chr.getClient()).thenReturn(client);
            when(chr.isLoggedIn()).thenReturn(true);
            when(chr.getMeso()).thenAnswer(call -> balance);
            when(chr.getInventory(any())).thenAnswer(call -> bags.get((InventoryType) call.getArgument(0)));
            when(chr.readyForSlotPurchase()).thenAnswer(call -> Thread.holdsLock(chr) && !frozen);
            when(chr.requiresMerchantReload()).thenAnswer(call -> frozen);
            when(chr.canHoldUniques(anyList())).thenReturn(true);
            when(chr.saveInventory(any())).thenAnswer(call -> save(call.getArgument(0)));
        }

        boolean save(InventorySettlement tx) throws SQLException {
            assertTrue(Thread.holdsLock(chr));
            if (before != null) {
                var hook = before;
                before = null;
                hook.run();
            }
            var saved = new ArrayList<Pair<Item, InventoryType>>();
            var expected = version.snapshot();
            for (var bag : bags.values()) {
                for (Item item : bag.list()) saved.add(new Pair<>(item, bag.getType()));
            }
            var batch = new ItemContainerVersion.Batch();
            try (var con = ds.getConnection(); var txn = new CharacterDataStore.SaveTransaction(con)) {
                row.setMeso(tx.nextBalance());
                BorrowedMapper.call(con, CharacterSaveMapper.class, m -> {
                    assertEquals(1, m.updateCharacter(row));
                    return null;
                });
                tx.beforeSave(con);
                assertTrue(tx.project(saved));
                ItemFactory.INVENTORY.saveItems(saved, id, con, expected, batch);
                tx.write(con, chr);
                if (failure == Failure.BEFORE_COMMIT) return false;
                frozen = true;
                txn.commit();
                batch.committed();
                if (failure == Failure.LOST_ACK) return false;
                assertTrue(tx.complete(chr));
                balance = tx.nextBalance();
                frozen = false;
                return true;
            } catch (SQLException e) {
                conflict = e;
                return false;
            }
        }

        int wallet() throws SQLException {
            return scalar("SELECT meso FROM characters WHERE id=" + id);
        }

        DueySettlement.Result claim(int packageId) throws SQLException {
            return DueySettlement.claim(client, packageId);
        }
    }

    private void rollbackAndRetry() throws Exception {
        var player = new Actor("parcelA");
        long second = 1_700_000_000_000L;
        for (long fraction : new long[]{0, 499, 500, 999}) {
            assertEquals(second, DueySettlement.sentTime(second + fraction).getTime());
        }
        int id = parcel(player.id, stack(12), 71);
        assertEquals(1, scalar("SELECT COUNT(*) FROM dueypackages WHERE PackageId=" + id
                + " AND ReceiverId=" + player.id + " AND `Timestamp` <= NOW(3)"));
        assertEquals(1, scalar("SELECT COUNT(*) FROM inventoryitems WHERE type=9 AND characterid=" + id
                + " AND itemid=4000000 AND inventorytype=4 AND quantity=12 AND petid=-1 AND expiration=-1"));
        assertFalse(DueySettlement.discard(id, player.id + 1, null));
        assertEquals(UNKNOWN, new Actor("parcelB").claim(id));
        assertEquals(1, pending(id));
        player.before = () -> {
            try {
                execute("UPDATE inventoryitems SET quantity=13 WHERE type=9 AND characterid=" + id);
            } catch (SQLException error) {
                throw new AssertionError(error);
            }
        };
        assertEquals(UNKNOWN, player.claim(id));
        assertNull(player.before, "The owner must reach the save hook before the conflict check");
        assertNotNull(player.conflict, "A changed parcel must fail inside the transaction");
        assertEquals(10000, player.wallet());
        assertEquals(1, contents(id));
        player.conflict = null;
        player.failure = Failure.BEFORE_COMMIT;
        assertEquals(UNKNOWN, player.claim(id));
        assertNull(player.conflict);
        assertEquals(10000, player.wallet());
        assertEquals(0, player.version.revision());
        assertTrue(player.bags.get(InventoryType.ETC).list().isEmpty());
        assertEquals(1, pending(id));
        assertEquals(1, contents(id));
        player.failure = Failure.NONE;
        assertEquals(OK, player.claim(id));
        assertEquals(10071, player.balance);
        assertEquals(player.balance, player.wallet());
        assertEquals(13, player.bags.get(InventoryType.ETC).getItem((short) 1).getQuantity());
        assertEquals(13, ItemFactory.INVENTORY.loadItems(player.id, false).getFirst().getLeft().getQuantity());
        assertEquals(0, pending(id));
        assertEquals(0, contents(id));
        assertEquals(UNKNOWN, player.claim(id));
        assertFalse(DueySettlement.discard(id, player.id, null));
        int cashOnly = parcel(player.id, null, 8);
        player.balance = Long.MAX_VALUE;
        assertEquals(UNKNOWN, player.claim(cashOnly));
        player.balance = 10071;
        assertEquals(OK, player.claim(cashOnly));
        assertEquals(10079, player.wallet());
    }

    private void expiryAndDiscard() throws Exception {
        var player = new Actor("parcelC");
        int stale = parcel(player.id, stack(5), 3);
        int fresh = parcel(player.id, stack(2), 8);
        execute("UPDATE dueypackages SET `Timestamp`=NOW() - INTERVAL 31 DAY WHERE PackageId=" + stale);
        assertEquals(UNKNOWN, player.claim(stale));
        assertFalse(DueySettlement.discard(fresh, player.id, DueySettlement.cutoff()));
        DueyProcessor.runDueyExpireSchedule();
        assertEquals(0, pending(stale));
        assertEquals(0, contents(stale));
        assertEquals(1, pending(fresh));
        execute("UPDATE dueypackages SET `Timestamp`=NOW() + INTERVAL 1 DAY WHERE PackageId=" + fresh);
        assertEquals(UNKNOWN, player.claim(fresh));
        assertEquals(1, pending(fresh));
        execute("UPDATE dueypackages SET `Timestamp`=NOW() WHERE PackageId=" + fresh);
        execute("UPDATE inventoryitems SET expiration=1 WHERE type=9 AND characterid=" + fresh);
        assertEquals(UNKNOWN, player.claim(fresh));
        assertTrue(DueySettlement.discard(fresh, player.id, null));
        assertFalse(DueySettlement.discard(fresh, player.id, null));
        assertEquals(0, contents(fresh));
        assertEquals(10000, player.wallet());

        int bad = parcel(player.id, stack(3), 0);
        execute("INSERT INTO inventoryitems (type,characterid,itemid,inventorytype,position,quantity,owner,flag,giftFrom) "
                + "VALUES (9," + bad + ",4000001,4,2,1,'',0,'')");
        assertEquals(UNKNOWN, player.claim(bad));
        assertFalse(DueySettlement.discard(bad, player.id, null));
        assertEquals(2, contents(bad));
        assertEquals(1, pending(bad));

        int full = parcel(player.id, stack(20), 20);
        for (short i = 1; i <= 8; i++) {
            player.bags.get(InventoryType.ETC).addItemAt(i, new Item(4000001, i, (short) 100));
        }
        assertEquals(FULL, player.claim(full));
        assertEquals(1, pending(full));
        assertEquals(10000, player.wallet());
    }

    /** 领取已读完预览、尚未写入时，另一个数据库事务抢先丢弃或另一个会话领取。 */
    private void race(boolean discard) throws Exception {
        var first = new Actor(discard ? "parcelD" : "parcelE");
        int id = parcel(first.id, stack(1), 88);
        var ready = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        first.before = () -> {
            ready.countDown();
            try {
                assertTrue(release.await(15, TimeUnit.SECONDS));
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                throw new AssertionError(error);
            }
        };
        try (var worker = Executors.newSingleThreadExecutor()) {
            var blocked = worker.submit(() -> isolated(() -> first.claim(id)));
            try {
                assertTrue(ready.await(15, TimeUnit.SECONDS));
                if (discard) {
                    assertTrue(DueySettlement.discard(id, first.id, null));
                } else {
                    var other = new Actor("parcelF", first.row);
                    assertEquals(OK, other.claim(id));
                }
            } finally {
                release.countDown();
            }
            assertEquals(UNKNOWN, blocked.get(20, TimeUnit.SECONDS));
        }
        assertEquals(discard ? 10000 : 10088, first.wallet());
        assertEquals(0, pending(id));
        assertEquals(0, contents(id));
        assertEquals(discard ? 0 : 1, ItemFactory.INVENTORY.loadItems(first.id, false).size());
        assertEquals(10000, first.balance);
    }

    private void equipmentAndUnknownCommit() throws Exception {
        var player = new Actor("parcelG");
        var sword = new Equip(1302248, (short) 1);
        sword.setWatk((short) 19);
        long identity = sword.getEquipmentInstanceId();
        int id = parcel(player.id, sword, 19);
        player.failure = Failure.LOST_ACK;
        DueyProcessor.dueyClaimPackage(player.client, id);
        assertTrue(player.frozen);
        verify(player.client).closeSession();
        verify(player.client, never()).sendPacket(any());
        assertEquals(10000, player.balance);
        assertEquals(10019, player.wallet());
        assertEquals(0, pending(id));
        assertEquals(0, contents(id));
        var gear = (Equip) ItemFactory.INVENTORY.loadItems(player.id, false).getFirst().getLeft();
        assertEquals(identity, gear.getEquipmentInstanceId());
        assertEquals(19, gear.getWatk());
        assertEquals(UNKNOWN, player.claim(id));
        int discard = parcel(player.id, new Equip(1302248, (short) 1), 0);
        assertTrue(DueySettlement.discard(discard, player.id, null));
        assertEquals(0, contents(discard));
    }

    private void sending() throws Exception {
        var sender = new Actor("parcelH");
        var receiver = new Actor("parcelI");
        var item = stack(9);
        var ticket = new Item(ItemId.QUICK_DELIVERY_TICKET, (short) 1, (short) 1);
        sender.bags.get(InventoryType.ETC).addItemAt((short) 1, item);
        sender.bags.get(InventoryType.CASH).addItemAt((short) 1, ticket);
        sender.failure = Failure.BEFORE_COMMIT;
        assertFalse(DueySettlement.send(sender.chr, (byte) 4, (short) 1, (short) 5, 12, 12, "test", receiver.id, true));
        assertEquals(9, item.getQuantity());
        assertEquals(10000, sender.wallet());
        assertSame(ticket, sender.bags.get(InventoryType.CASH).getItem((short) 1));
        assertEquals(0, latest(receiver.id));
        sender.failure = Failure.NONE;
        assertTrue(DueySettlement.send(sender.chr, (byte) 4, (short) 1, (short) 5, 12, 12, "test", receiver.id, true));
        assertEquals(4, item.getQuantity());
        assertEquals(9988, sender.wallet());
        assertTrue(sender.bags.get(InventoryType.CASH).list().isEmpty());
        assertEquals(OK, receiver.claim(latest(receiver.id)));
        assertEquals(10012, receiver.wallet());
        assertEquals(5, receiver.bags.get(InventoryType.ETC).getItem((short) 1).getQuantity());
    }
}
