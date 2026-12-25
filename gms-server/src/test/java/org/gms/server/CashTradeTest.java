package org.gms.server;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.config.GameConfig;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.GameLoginMapper;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.net.server.channel.handlers.PlayerInteractionHandler;
import org.gms.net.server.coordinator.world.InviteCoordinator;
import org.gms.server.maps.MapleMap;
import org.gms.util.DatabaseConnection;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.awt.Point;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.sql.Connection;
import java.sql.Date;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CashTradeTest {
    private static final AtomicInteger next = new AtomicInteger(8275000);

    private static final class Player {
        final int id = next.incrementAndGet();
        final Character chr = mock(Character.class);
        final Client client = mock(Client.class);
        final Inventory bag = new Inventory(chr, InventoryType.CASH, (short) 18);
        final AtomicLong wallet = new AtomicLong(100_000);

        private void field(String name, Object value) {
            try {
                Field field = Character.class.getDeclaredField(name);
                field.setAccessible(true);
                field.set(chr, value);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        }

        Player(MapleMap map) {
            field("meso", wallet);
            field("petLock", new ReentrantLock());
            AtomicReference<Trade> active = new AtomicReference<>();
            when(chr.getId()).thenReturn(id);
            when(chr.getAccountId()).thenReturn(id);
            when(client.getAccID()).thenReturn(id);
            when(client.getSessionId()).thenReturn((long) id);
            when(chr.getClient()).thenReturn(client);
            when(client.getPlayer()).thenReturn(chr);
            when(client.tryacquireClient()).thenReturn(true);
            when(chr.getTrade()).thenAnswer(call -> active.get());
            doAnswer(call -> { active.set(call.getArgument(0)); return null; }).when(chr).setTrade(any());
            when(chr.isAlive()).thenReturn(true);
            when(chr.isLoggedInWorld()).thenReturn(true);
            when(chr.getMap()).thenReturn(map);
            when(chr.getPosition()).thenReturn(new Point());
            when(map.getCharacterById(id)).thenReturn(chr);
            when(chr.getMeso()).thenAnswer(call -> wallet.get());
            when(chr.canHoldMeso(anyLong())).thenReturn(true);
            when(chr.settleTrade(anyLong(), anyLong(), any())).thenCallRealMethod();
            when(chr.ownsTradeSession(client)).thenReturn(true);
            for (InventoryType type : InventoryType.values()) {
                when(chr.getInventory(type)).thenReturn(type == InventoryType.CASH ? bag : new Inventory(chr, type, (short) 24));
            }
        }

        void send(int action, Consumer<ByteBuf> data) {
            ByteBuf body = Unpooled.buffer().writeByte(action);
            try {
                data.accept(body);
                new PlayerInteractionHandler().handlePacket(new ByteBufInPacket(body), client);
            } finally {
                body.release();
            }
        }

        void authenticate(int op, int target, int date) {
            send(14, p -> p.writeByte(op).writeByte(6).writeIntLE(target).writeIntLE(date));
        }

        void offer(int pos, int count, int target) {
            send(15, p -> p.writeByte(5).writeShortLE(pos).writeShortLE(count).writeByte(target));
        }

        void fill(int id, short count) {
            for (short slot = 1; slot <= 18; slot++) {
                Item item = new Item(id, slot, count);
                item.setSN(200 + slot);
                bag.addItem(item);
            }
        }

        void confirm(int own, int other, long payment, long income, boolean corrupt) {
            send(17, p -> {
                p.writeByte(Integer.bitCount(own));
                for (short slot = 1; slot <= 18; slot++) {
                    if ((own & (1 << (slot - 1))) == 0) continue;
                    Item item = bag.getItem(slot);
                    var bytes = ByteBuffer.allocate(7).order(ByteOrder.LITTLE_ENDIAN)
                            .putInt(item.getItemId()).putShort(item.getQuantity()).put((byte) slot);
                    var crc = new CRC32();
                    crc.update(bytes.array());
                    p.writeIntLE(item.getItemId()).writeIntLE((int) crc.getValue() ^ (corrupt ? 1 : 0));
                }
                p.writeIntLE(own).writeIntLE(other).writeLongLE(payment).writeLongLE(income);
            });
        }
    }

    private static final class Room implements AutoCloseable {
        final MockedStatic<PacketCreator> packets = mockStatic(PacketCreator.class);
        final MockedStatic<GameConfig> settings = mockStatic(GameConfig.class);
        final MockedStatic<TimerManager> timer = mockStatic(TimerManager.class);
        final MockedStatic<ItemInformationProvider> data = mockStatic(ItemInformationProvider.class);
        final MockedStatic<DatabaseConnection> db = mockStatic(DatabaseConnection.class);
        final MockedStatic<BorrowedMapper> mapper = mockStatic(BorrowedMapper.class);
        final MockedStatic<TradePersistence> persistence = mockStatic(TradePersistence.class);
        final MapleMap map = mock(MapleMap.class);
        final Player a = new Player(map), b = new Player(map);
        final AtomicInteger invite = new AtomicInteger();
        final AtomicInteger receipts = new AtomicInteger();
        final GameLoginMapper.Session session = new GameLoginMapper.Session();

        Room() throws Exception {
            var info = mock(ItemInformationProvider.class);
            data.when(ItemInformationProvider::getInstance).thenReturn(info);
            when(info.getSlotMax(any(), anyInt())).thenReturn((short) 100);
            when(info.itemExists(anyInt())).thenReturn(true);
            when(info.isCash(anyInt())).thenReturn(true);
            when(info.isUnmerchable(anyInt())).thenReturn(true);
            settings.when(() -> GameConfig.getServerInt("trade_limit_meso_under_level")).thenReturn(-1);
            var scheduler = mock(TimerManager.class);
            timer.when(TimerManager::getInstance).thenReturn(scheduler);
            var connection = mock(Connection.class);
            db.when(DatabaseConnection::getConnection).thenReturn(connection);
            session.setBirthday(Date.valueOf("1990-03-19"));
            session.setState(Client.LOGIN_LOGGEDIN);
            mapper.when(() -> BorrowedMapper.call(eq(connection), eq(GameLoginMapper.class), any()))
                    .thenReturn(session);
            persistence.when(() -> TradePersistence.write(any(), any(), any())).thenAnswer(call -> {
                assertTrue(call.getArgument(2, java.util.function.BooleanSupplier.class).getAsBoolean());
                receipts.incrementAndGet();
                return TradePersistence.Outcome.COMMITTED;
            });
            packets.when(() -> PacketCreator.cashTradeInvite(eq(a.chr), anyInt())).thenAnswer(call -> {
                invite.set(call.getArgument(1));
                return null;
            });
        }

        void invite() {
            a.authenticate(0, b.id, 19900319);
            a.send(0, p -> p.writeByte(6).writeByte(0));
            a.send(2, p -> p.writeIntLE(b.id));
            assertTrue(invite.get() > 0);
            assertTrue(b.chr.getTrade().cashInvitation(invite.get()));
        }

        void join() {
            invite();
            b.authenticate(4, invite.get(), 19900319);
            b.send(4, p -> p.writeIntLE(invite.get()).writeShortLE(0));
            assertTrue(a.chr.getTrade().isFullTrade());
            assertTrue(b.chr.getTrade().isFullTrade());
        }

        void closed(int expectedReceipts) {
            assertNull(a.chr.getTrade());
            assertNull(b.chr.getTrade());
            assertEquals(expectedReceipts, receipts.get());
        }

        @Override public void close() {
            InviteCoordinator.removeInvite(InviteCoordinator.InviteType.TRADE, b.id);
            persistence.close();
            mapper.close();
            db.close();
            data.close();
            timer.close();
            settings.close();
            packets.close();
        }
    }

    @Test
    void requiresBothSessionsAndAnExactInvitationWithOneUseCredentials() throws Exception {
        try (Room r = new Room()) {
            r.a.send(0, p -> p.writeByte(6).writeByte(0));
            r.closed(0);
            r.invite();
            int id = r.invite.get();
            r.b.send(3, p -> p.writeIntLE(id ^ 1));
            r.b.send(4, p -> {});
            assertTrue(r.b.chr.getTrade().cashInvitation(id));
            r.b.send(4, p -> p.writeIntLE(id).writeShortLE(0));
            r.closed(0);
            r.a.send(0, p -> p.writeByte(6).writeByte(0));
            r.closed(0);
            r.invite();
            r.b.authenticate(4, r.invite.get(), 20010229);
            r.closed(0);
            r.invite();
            r.b.send(3, p -> p.writeIntLE(r.invite.get()));
            r.closed(0);
        }
    }

    @Test
    void rejectDefaultBirthdayAndThrottleFailures() throws Exception {
        try (Room r = new Room()) {
            r.session.setBirthday(Date.valueOf("2005-05-11"));
            r.a.authenticate(0, r.b.id, 20050511);
            r.packets.verify(() -> PacketCreator.cashTradeValidation(0, 2, r.b.id));
            r.session.setBirthday(Date.valueOf("1990-03-19"));
            for (int i = 0; i < 4; i++) r.a.authenticate(0, r.b.id, 19900320);
            r.a.authenticate(0, r.b.id, 19900319);
            r.packets.verify(() -> PacketCreator.cashTradeValidation(0, 3, r.b.id));
            r.a.send(0, p -> p.writeByte(6).writeByte(0));
            r.closed(0);
        }
    }

    @Test
    void eighteenWholeStacksOnBothSidesSettleOnceWithBoundCopiesAndTax() throws Exception {
        try (Room r = new Room()) {
            r.join();
            r.a.fill(5072000, (short) 2);
            r.b.fill(5130000, (short) 3);
            r.a.offer(1, 1, 1);
            r.a.offer(1, 2, 0);
            r.a.offer(1, 2, 19);
            assertTrue(r.a.chr.getTrade().getItems().isEmpty());
            for (int i = 18; i > 0; i--) {
                r.a.offer(i, 2, i);
                r.b.offer(i, 3, i);
            }
            r.a.send(16, p -> p.writeLongLE(100_000));
            int all = (1 << 18) - 1;
            r.a.confirm(all, all, 100_000, 0, false);
            r.b.send(16, p -> p.writeLongLE(1));
            r.b.confirm(all, all, 0, 100_000, false);
            r.closed(1);
            assertEquals(0, r.a.wallet.get());
            assertEquals(199_200, r.b.wallet.get());
            for (short pos = 1; pos <= 18; pos++) {
                var incoming = r.a.bag.getItem(pos);
                assertEquals(5130000, incoming.getItemId());
                assertTrue(CashTradeRules.bound(incoming));
                assertFalse(CashTradeRules.allowed(incoming, 3, 0));
                assertTrue(CashTradeRules.bound(r.b.bag.getItem(pos)));
            }
        }
    }

    @Test
    void omittingLastPageFromCashConfirmationDoesNotTransfer() throws Exception {
        try (Room r = new Room()) {
            r.join();
            r.a.fill(5072000, (short) 2);
            r.a.offer(18, 2, 18);
            r.a.offer(1, 2, 1);
            assertEquals(2, r.a.chr.getTrade().getItems().size());
            r.a.confirm(1, 0, 0, 0, false);
            r.closed(0);
            assertEquals(2, r.a.bag.getItem((short) 18).getQuantity());
            assertNull(r.b.bag.getItem((short) 1));
        }
    }

    @Test
    void rejectBadChecksumLegacyPacketGoldOnlyChangedSourceAndFullInventories() throws Exception {
        for (int scenario = 0; scenario < 6; scenario++) {
            try (Room r = new Room()) {
                r.join();
                r.a.fill(5072000, (short) 2);
                if (scenario != 2) r.a.offer(1, 2, 1);
                if (scenario == 0) r.a.confirm(1, 0, 0, 0, true);
                if (scenario == 1) r.a.send(17, p -> p.writeZero(24));
                if (scenario == 2) r.a.confirm(0, 0, 0, 0, false);
                if (scenario >= 3) {
                    if (scenario == 3) r.b.fill(5130000, (short) 4);
                    if (scenario == 4) r.a.bag.getItem((short) 1).setGiftFrom("changed");
                    if (scenario == 5) r.a.wallet.set(Long.MAX_VALUE);
                    r.b.send(16, p -> p.writeLongLE(1));
                    r.a.confirm(1, 0, 0, 1, false);
                    r.b.confirm(0, 1, 1, 0, false);
                }
                r.closed(0);
                assertFalse(r.a.bag.getItem((short) 1).hasUntradeableFlag());
                assertEquals(2, r.a.bag.getItem((short) 1).getQuantity());
                assertEquals(100_000, r.b.wallet.get());
            }
        }
    }

    @Test
    void concurrentDisconnectsNeverDebitAnUnsettledCashRoom() throws Exception {
        try (Room r = new Room()) {
            r.join();
            r.a.fill(5072000, (short) 2);
            r.a.offer(1, 2, 1);
            r.b.send(16, p -> p.writeLongLE(500));
            r.a.confirm(1, 0, 0, 500, false);
            var barrier = new CyclicBarrier(2);
            try (var pool = Executors.newFixedThreadPool(2)) {
                var a = pool.submit(() -> { barrier.await(); Trade.cancelTrade(r.a.chr, Trade.TradeResult.PARTNER_CANCEL); return null; });
                var b = pool.submit(() -> { barrier.await(); Trade.cancelTrade(r.b.chr, Trade.TradeResult.PARTNER_CANCEL); return null; });
                a.get(5, TimeUnit.SECONDS);
                b.get(5, TimeUnit.SECONDS);
            }
            r.closed(0);
            assertEquals(100_000, r.b.wallet.get());
            assertFalse(r.a.bag.getItem((short) 1).hasUntradeableFlag());
        }
    }
}
