package org.gms.server;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.Pet;
import org.gms.client.inventory.TradeOffer;
import org.gms.config.GameConfig;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.net.server.channel.handlers.PlayerInteractionHandler;
import org.gms.server.maps.MapleMap;
import org.gms.util.DatabaseConnection;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;

import java.awt.Point;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@org.junit.jupiter.api.extension.ExtendWith(org.gms.support.OfflineGameContext.class)
class TradeSettlementTest {
    @org.junit.jupiter.api.BeforeAll
    static void initializeWithoutMapTemplates() throws ClassNotFoundException {
        // 结算使用数字格式化，避免首次加载常量时扫描真实地图资源。
        try (var templates = mockStatic(org.gms.provider.DataProviderFactory.class);
             var items = mockStatic(ItemInformationProvider.class)) {
            var empty = mock(org.gms.provider.DataProvider.class);
            when(empty.getRoot()).thenReturn(mock(org.gms.provider.DataDirectoryEntry.class));
            templates.when(() -> org.gms.provider.DataProviderFactory.getDataProvider(any())).thenReturn(empty);
            items.when(ItemInformationProvider::getInstance).thenReturn(mock(ItemInformationProvider.class));
            Class.forName(org.gms.constants.game.GameConstants.class.getName());
            Class.forName(Equip.class.getName());
        }
    }

    private static void field(Character chr, String name, Object value) {
        try {
            Field field = Character.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(chr, value);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static final class Side {
        final Character chr = mock(Character.class);
        final Client client = mock(Client.class);
        final AtomicLong wallet;
        final Trade trade;
        final Inventory bag;
        final Item original;

        Side(int id, int count, long balance) {
            this(id, count, balance, 1);
        }

        Side(int id, int count, long balance, int slots) {
            bag = new Inventory(chr, InventoryType.USE, (short) slots);
            wallet = new AtomicLong(balance);
            field(chr, "meso", wallet);
            field(chr, "petLock", new ReentrantLock());
            trade = new Trade((byte) (id - 1), chr);
            AtomicReference<Trade> active = new AtomicReference<>(trade);
            when(chr.getTrade()).thenAnswer(call -> active.get());
            doAnswer(call -> { active.set(call.getArgument(0)); return null; }).when(chr).setTrade(any());
            when(chr.getClient()).thenReturn(client);
            when(client.getPlayer()).thenReturn(chr);
            when(client.tryacquireClient()).thenReturn(true);
            when(chr.getId()).thenReturn(id);
            when(chr.getAccountId()).thenReturn(id);
            when(chr.getPosition()).thenReturn(new Point());
            when(chr.getMeso()).thenAnswer(call -> wallet.get());
            when(chr.canHoldMeso(anyLong())).thenReturn(true);
            when(chr.settleTrade(anyLong(), anyLong(), any())).thenCallRealMethod();
            when(chr.ownsTradeSession(client)).thenReturn(true);
            for (InventoryType type : InventoryType.values()) {
                when(chr.getInventory(type)).thenReturn(type == InventoryType.USE ? bag : new Inventory(chr, type, (short) 24));
            }
            for (short slot = 1; slot <= slots; slot++) {
                bag.addItem(new Item(2000000 + id + 2 * (slot - 1), slot, (short) count));
            }
            original = bag.getItem((short) 1);
            trade.setFullTrade(true);
        }

        void offer(Side other, long amount) {
            offer(other, amount, 0);
        }

        void offer(Side other, long amount, int targetOffset) {
            trade.setPartner(other.trade);
            other.trade.setPartner(trade);
            for (byte slot = 1; slot <= bag.getSlotLimit(); slot++) {
                Item item = bag.getItem(slot);
                assertTrue(trade.addItem(TradeOffer.create(bag, item, item.getQuantity(), (byte) (slot + targetOffset))));
            }
            trade.setMeso(amount);
            assertSame(original, bag.getItem((short) 1));
        }
    }

    private static void checkBag(Side side, int firstId, int count) {
        for (short pos = 1; pos <= side.bag.getSlotLimit(); pos++) {
            assertEquals(firstId + 2 * (pos - 1), side.bag.getItem(pos).getItemId());
            assertEquals(count, side.bag.getItem(pos).getQuantity());
        }
    }

    private static void confirm(Side side, Consumer<ByteBuf> payload) {
        ByteBuf request = Unpooled.buffer().writeByte(0x11);
        try {
            payload.accept(request);
            new PlayerInteractionHandler().handlePacket(new ByteBufInPacket(request), side.client);
        } finally {
            request.release();
        }
    }

    private static Consumer<ByteBuf> seen(int own, int peer, long amount, long received) {
        return body -> body.writeIntLE(own).writeIntLE(peer).writeLongLE(amount).writeLongLE(received);
    }

    private static final Consumer<ByteBuf> LEGACY = body -> {};

    private void runExchange(boolean changeBeforeConfirmation, int slots, int guestOffset) {
        runExchange(changeBeforeConfirmation, slots, guestOffset, TradePersistence.Outcome.COMMITTED);
    }

    private void runExchange(boolean changeBeforeConfirmation, int slots, int guestOffset,
                             TradePersistence.Outcome outcome) {
        try (var packets = mockStatic(PacketCreator.class);
             var settings = mockStatic(GameConfig.class);
             var itemData = mockStatic(ItemInformationProvider.class);
             var persistence = mockStatic(TradePersistence.class)) {
            ItemInformationProvider provider = mock(ItemInformationProvider.class);
            itemData.when(ItemInformationProvider::getInstance).thenReturn(provider);
            when(provider.getSlotMax(any(), anyInt())).thenReturn((short) 100);
            settings.when(() -> GameConfig.getServerInt("trade_limit_meso_under_level")).thenReturn(-1);
            List<Long> amounts = new ArrayList<>();
            AtomicLong written = new AtomicLong();
            Side a = new Side(1, 7, Long.MAX_VALUE, slots);
            Side b = new Side(2, 9, 180, slots);
            persistence.when(() -> TradePersistence.write(any(), any(), any())).thenAnswer(call -> {
                var left = call.getArgument(0, TradePersistence.Snapshot.class);
                var right = call.getArgument(1, TradePersistence.Snapshot.class);
                assertTrue(call.getArgument(2, java.util.function.BooleanSupplier.class).getAsBoolean());
                assertTrue(Thread.holdsLock(a.chr) && Thread.holdsLock(b.chr));
                // 写入的是最终投影，在线角色此时尚未改变。
                assertSame(a.original, a.bag.getItem((short) 1));
                assertSame(b.original, b.bag.getItem((short) 1));
                assertEquals(Long.MAX_VALUE, a.wallet.get());
                assertEquals(180, b.wallet.get());
                assertEquals(slots, left.items().size());
                assertEquals(slots, right.items().size());
                assertTrue(left.items().stream().allMatch(pair -> pair.getLeft().getQuantity() == 9));
                assertTrue(right.items().stream().allMatch(pair -> pair.getLeft().getQuantity() == 7));
                assertEquals(Long.MAX_VALUE - 99900, left.balance());
                assertEquals(99280, right.balance());
                for (var snapshot : List.of(left, right)) {
                    amounts.add(snapshot.receipt().meso());
                    amounts.add(snapshot.receipt().fee());
                }
                written.addAndGet(2);
                return outcome;
            });
            MapleMap shared = mock(MapleMap.class);
            when(a.chr.getMap()).thenReturn(shared);
            when(b.chr.getMap()).thenReturn(shared);
            when(a.chr.isLoggedInWorld()).thenReturn(true);
            when(b.chr.isLoggedInWorld()).thenReturn(true);
            a.offer(b, 100000);
            b.offer(a, 100, guestOffset);
            int own = (1 << slots) - 1;
            int peer = own << guestOffset;
            boolean extended = slots + guestOffset > 9;
            var hostView = extended ? seen(own, peer, 100000, 100) : LEGACY;
            var guestView = extended ? seen(peer, own, 100, 100000) : LEGACY;
            assertEquals(Long.MAX_VALUE, a.wallet.get());
            assertEquals(180, b.wallet.get());
            confirm(a, hostView);
            confirm(a, hostView);
            assertSame(a.original, a.bag.getItem((short) 1));
            if (changeBeforeConfirmation) a.bag.getItem((short) slots).setGiftFrom("changed");
            confirm(b, guestView);
            confirm(b, guestView);
            Trade.cancelTrade(a.chr, Trade.TradeResult.PARTNER_CANCEL);
            assertNull(a.chr.getTrade());
            assertNull(b.chr.getTrade());
            if (!changeBeforeConfirmation && outcome != TradePersistence.Outcome.COMMITTED) {
                assertEquals(2, written.get());
                checkBag(a, 2000001, 7);
                checkBag(b, 2000002, 9);
                assertEquals(Long.MAX_VALUE, a.wallet.get());
                assertEquals(180, b.wallet.get());
                packets.verify(() -> PacketCreator.modifyInventory(eq(true), anyList()), never());
                boolean unknown = outcome == TradePersistence.Outcome.UNKNOWN;
                for (Side side : List.of(a, b)) {
                    verify(side.chr, times(unknown ? 1 : 0)).requireInventoryReload();
                    verify(side.client, times(unknown ? 1 : 0)).closeSession();
                }
                packets.verify(() -> PacketCreator.getTradeResult(anyByte(), anyByte()), times(unknown ? 0 : 2));
                return;
            }
            if (changeBeforeConfirmation) {
                checkBag(a, 2000001, 7);
                checkBag(b, 2000002, 9);
                assertTrue(amounts.isEmpty());
                assertEquals(0, written.get());
                assertSame(a.original, a.bag.getItem((short) 1));
                assertSame(b.original, b.bag.getItem((short) 1));
                assertEquals(Long.MAX_VALUE, a.wallet.get());
                assertEquals(180, b.wallet.get());
            } else {
                assertEquals(List.of(100000L, 800L, 100L, 0L), amounts);
                assertEquals(2, written.get());
                checkBag(a, 2000002, 9);
                checkBag(b, 2000001, 7);
                packets.verify(() -> PacketCreator.modifyInventory(eq(true), anyList()), times(4 * slots));
                assertEquals(Long.MAX_VALUE - 99900, a.wallet.get());
                assertEquals(99280, b.wallet.get());
                verify(a.chr).updateSingleStat(org.gms.client.Stat.MESO, Long.MAX_VALUE - 99900);
                verify(b.chr).updateSingleStat(org.gms.client.Stat.MESO, 99280);
            }
        }
    }

    @Test
    void rollbackCancelsAndUnknownFreezesBothRolesWithoutReissuingItems() {
        runExchange(false, 18, 0, TradePersistence.Outcome.FAILED);
        runExchange(false, 18, 0, TradePersistence.Outcome.UNKNOWN);
    }

    @Test
    void bothConfirmSwapFullBagsAndApplyFeeExactlyOnce() {
        runExchange(false, 1, 0);
    }

    @Test
    void changedOfferAbortsBothSidesAndDoesNotWriteAReceipt() {
        runExchange(true, 1, 0);
    }

    @Test
    void bothPagesSwapAllEighteenSlotsOnEachSide() {
        runExchange(false, 18, 0);
    }

    @Test
    void changedEighteenthOfferAbortsTheWholeExchange() {
        runExchange(true, 18, 0);
    }

    @Test
    void legacyCanSettleAllNineVisibleSlots() {
        runExchange(false, 9, 0);
    }

    @Test
    void extendedConfirmationUsesEachSeatsOwnPerspective() {
        runExchange(false, 1, 17);
    }

    private static void rejectConfirmation(boolean hostAlreadyLocked, Consumer<ByteBuf> invalid) {
        try (var packets = mockStatic(PacketCreator.class);
             var db = mockStatic(DatabaseConnection.class)) {
            Side host = new Side(1, 7, 10_000_000_000L);
            Side guest = new Side(2, 9, 180);
            host.offer(guest, 10_000_000_000L);
            guest.offer(host, 100, 17);
            if (hostAlreadyLocked) {
                confirm(host, seen(1, 1 << 17, 10_000_000_000L, 100));
                packets.verify(PacketCreator::getTradeConfirmation);
            }
            confirm(hostAlreadyLocked ? guest : host, invalid);
            assertNull(host.chr.getTrade());
            assertNull(guest.chr.getTrade());
            packets.verify(() -> PacketCreator.getTradeResult((byte) 0, (byte) 8));
            packets.verify(() -> PacketCreator.getTradeResult((byte) 1, (byte) 8));
            assertSame(host.original, host.bag.getItem((short) 1));
            assertSame(guest.original, guest.bag.getItem((short) 1));
            assertEquals(10_000_000_000L, host.wallet.get());
            assertEquals(180, guest.wallet.get());
            db.verifyNoInteractions();
        }
    }

    @Test
    void legacyCannotApproveEitherSeatsSecondPage() {
        rejectConfirmation(false, LEGACY);
        rejectConfirmation(true, LEGACY);
    }

    @Test
    void lateOfferWrongSlotAndStaleGoldCancelBothWithoutCommitting() {
        rejectConfirmation(false, seen(1, 0, 10_000_000_000L, 100));
        rejectConfirmation(true, seen(1 << 16, 1, 100, 10_000_000_000L));
        rejectConfirmation(false, seen(1, 1 << 17, 10_000_000_000L, 99));
        rejectConfirmation(true, seen(1 << 17, 1, 100, 10_000_000_000L - (1L << 32)));
        rejectConfirmation(true, seen(1 << 17, 1, 101, 10_000_000_000L));
    }

    @Test
    void malformedConfirmationNeverLeavesOnePlayerLocked() {
        for (int length : new int[]{1, 23, 25}) {
            rejectConfirmation(true, body -> body.writeZero(length));
        }
    }

    private static void disconnect(Side side, CyclicBarrier barrier) throws Exception {
        barrier.await(5, TimeUnit.SECONDS);
        side.chr.closeTrade();
    }

    @Test
    void concurrentDisconnectsCancelBothFullPagesOnlyOnce() throws Exception {
        Side a = new Side(1, 7, 200, 18);
        Side b = new Side(2, 9, 300, 18);
        doCallRealMethod().when(a.chr).closeTrade();
        doCallRealMethod().when(b.chr).closeTrade();
        try (var data = mockStatic(ItemInformationProvider.class)) {
            data.when(ItemInformationProvider::getInstance).thenReturn(mock(ItemInformationProvider.class));
            a.offer(b, 100);
            b.offer(a, 150);
            confirm(a, seen(0x3ffff, 0x3ffff, 100, 150));
        }
        assertFalse(a.trade.canAddItem(a.bag, (short) 1, (byte) 1));
        assertSame(a.trade, a.chr.getTrade());
        CyclicBarrier barrier = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> { disconnect(a, barrier); return null; });
            var second = pool.submit(() -> { disconnect(b, barrier); return null; });
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        for (Side side : List.of(a, b)) {
            assertNull(side.chr.getTrade());
            verify(side.chr).setTrade(null);
            assertTrue(side.trade.getItems().isEmpty());
            verify(side.chr, never()).settleTrade(anyLong(), anyLong(), any());
        }
        checkBag(a, 2000001, 7);
        checkBag(b, 2000002, 9);
        assertEquals(200, a.wallet.get());
        assertEquals(300, b.wallet.get());
    }

    @Test
    void equipmentAndFlameChangesInvalidateTheOffer() {
        Inventory bag = new Inventory(mock(Character.class), InventoryType.EQUIP, (short) 1);
        Equip equip = new Equip(1000000, (short) 1);
        bag.addItem(equip);
        equip.setArc(120);
        equip.setAut(45);
        var offer = TradeOffer.create(bag, equip, (short) 1, (byte) 2);
        assertNotNull(offer);
        assertEquals(120, ((Equip) offer.item()).getArc());
        assertEquals(45, ((Equip) offer.item()).getAut());
        equip.setStr((short) 12);
        assertFalse(offer.current());
        equip.setStr((short) 0);
        assertTrue(offer.current());
        equip.getNirvanaFlame().setNstr((short) 3);
        assertFalse(offer.current());
    }

    @Test
    void petDeliveryChecksItsPreparedCopyAndDoesNotReloadInsideBagLocks() {
        try (var pets = mockStatic(Pet.class); var provider = mockStatic(ItemInformationProvider.class)) {
            provider.when(ItemInformationProvider::getInstance).thenReturn(mock(ItemInformationProvider.class));
            Pet original = mock(Pet.class), first = mock(Pet.class), changed = mock(Pet.class);
            for (Pet p : List.of(original, first, changed)) when(p.getUniqueId()).thenReturn(71);
            when(changed.getName()).thenReturn("changed");
            pets.when(() -> Pet.loadFromDb(5000000, (short) 1, 71)).thenReturn(original, changed, first);
            Item item = new Item(5000000, (short) 1, (short) 1, 71);
            Side side = new Side(1, 3, 0);
            Inventory bag = new Inventory(side.chr, InventoryType.CASH, (short) 1);
            when(side.chr.getInventory(InventoryType.CASH)).thenReturn(bag);
            assertNull(Trade.planDelivery(side.client, List.of(item)));
            InventoryTransfer delivery = Trade.planDelivery(side.client, List.of(item));
            assertNotNull(delivery);
            assertTrue(delivery.apply(() -> true));
            assertSame(first, bag.getItem((short) 1).getPet());
            pets.verify(() -> Pet.loadFromDb(5000000, (short) 1, 71), times(3));
        }
    }

    @Test
    void petIdentityAndSummonStateRemainPartOfTheOffer() {
        try (var pets = mockStatic(Pet.class)) {
            Pet original = mock(Pet.class), shown = mock(Pet.class);
            when(original.getUniqueId()).thenReturn(71);
            when(shown.getUniqueId()).thenReturn(71);
            pets.when(() -> Pet.loadFromDb(5000000, (short) 1, 71)).thenReturn(original, shown);
            Inventory bag = new Inventory(mock(Character.class), InventoryType.CASH, (short) 1);
            Item item = new Item(5000000, (short) 1, (short) 1, 71);
            bag.addItem(item);
            TradeOffer offer = TradeOffer.create(bag, item, (short) 1, (byte) 2);
            assertNotNull(offer);
            assertEquals(71, offer.item().getPetId());
            when(original.isSummoned()).thenReturn(true);
            assertFalse(offer.current());
            when(original.isSummoned()).thenReturn(false);
            when(original.getUniqueId()).thenReturn(72);
            assertFalse(offer.current());
        }
    }
}
