package org.gms.server;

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
import org.gms.server.maps.MapleMap;
import org.gms.util.DatabaseConnection;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;

import java.awt.Point;
import java.lang.reflect.Field;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TradeSettlementTest {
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
        final Inventory bag = new Inventory(chr, InventoryType.USE, (short) 1);
        final Item original;

        Side(int id, int count, long balance) {
            wallet = new AtomicLong(balance);
            field(chr, "meso", wallet);
            field(chr, "petLock", new ReentrantLock());
            trade = new Trade((byte) (id - 1), chr);
            AtomicReference<Trade> active = new AtomicReference<>(trade);
            when(chr.getTrade()).thenAnswer(call -> active.get());
            doAnswer(call -> { active.set(call.getArgument(0)); return null; }).when(chr).setTrade(any());
            when(chr.getClient()).thenReturn(client);
            when(client.getPlayer()).thenReturn(chr);
            when(chr.getId()).thenReturn(id);
            when(chr.getPosition()).thenReturn(new Point());
            when(chr.getMeso()).thenAnswer(call -> wallet.get());
            when(chr.canHoldMeso(anyLong())).thenReturn(true);
            when(chr.settleTrade(anyLong(), anyLong(), any())).thenCallRealMethod();
            when(chr.getInventory(InventoryType.USE)).thenReturn(bag);
            when(chr.getInventory(InventoryType.EQUIPPED)).thenReturn(
                    new Inventory(chr, InventoryType.EQUIPPED, (short) 24));
            original = new Item(2000000 + id, (short) 1, (short) count);
            bag.addItem(original);
            trade.setFullTrade(true);
        }

        void offer(Side other, long amount) {
            trade.setPartner(other.trade);
            other.trade.setPartner(trade);
            assertTrue(trade.addItem(TradeOffer.create(bag, original, original.getQuantity(), (byte) 1)));
            trade.setMeso(amount);
            assertSame(original, bag.getItem((short) 1));
        }
    }

    private void runExchange(boolean changeBeforeConfirmation) {
        try (var packets = mockStatic(PacketCreator.class);
             var settings = mockStatic(GameConfig.class);
             var itemData = mockStatic(ItemInformationProvider.class);
             var db = mockStatic(DatabaseConnection.class)) {
            ItemInformationProvider provider = mock(ItemInformationProvider.class);
            itemData.when(ItemInformationProvider::getInstance).thenReturn(provider);
            when(provider.getSlotMax(any(), anyInt())).thenReturn((short) 100);
            settings.when(() -> GameConfig.getServerInt("trade_limit_meso_under_level")).thenReturn(-1);
            Connection connection = mock(Connection.class);
            PreparedStatement statement = mock(PreparedStatement.class);
            db.when(DatabaseConnection::getConnection).thenReturn(connection);
            when(connection.prepareStatement(anyString())).thenReturn(statement);
            // 验证两个方向的毛额和手续费，兼容逐条写入及双向一条语句。
            List<Long> amounts = new ArrayList<>();
            doAnswer(call -> {
                amounts.add(call.getArgument(1));
                return null;
            }).when(statement).setLong(anyInt(), anyLong());
            AtomicLong written = new AtomicLong();
            when(statement.executeUpdate()).thenAnswer(call -> {
                written.incrementAndGet();
                return 1;
            });
            when(statement.execute()).thenAnswer(call -> {
                written.addAndGet(2);
                return false;
            });
            when(statement.getUpdateCount()).thenReturn(2);
            Side a = new Side(1, 7, Long.MAX_VALUE);
            Side b = new Side(2, 9, 180);
            MapleMap shared = mock(MapleMap.class);
            when(a.chr.getMap()).thenReturn(shared);
            when(b.chr.getMap()).thenReturn(shared);
            when(a.chr.isLoggedInWorld()).thenReturn(true);
            when(b.chr.isLoggedInWorld()).thenReturn(true);
            a.offer(b, 100000);
            b.offer(a, 100);
            assertEquals(Long.MAX_VALUE, a.wallet.get());
            assertEquals(180, b.wallet.get());
            Trade.completeTrade(a.chr);
            Trade.completeTrade(a.chr);
            assertSame(a.original, a.bag.getItem((short) 1));
            if (changeBeforeConfirmation) a.original.setGiftFrom("changed");
            Trade.completeTrade(b.chr);
            Trade.completeTrade(b.chr);
            Trade.cancelTrade(a.chr, Trade.TradeResult.PARTNER_CANCEL);
            assertNull(a.chr.getTrade());
            assertNull(b.chr.getTrade());
            if (changeBeforeConfirmation) {
                assertTrue(amounts.isEmpty());
                assertEquals(0, written.get());
                assertSame(a.original, a.bag.getItem((short) 1));
                assertSame(b.original, b.bag.getItem((short) 1));
                assertEquals(Long.MAX_VALUE, a.wallet.get());
                assertEquals(180, b.wallet.get());
            } else {
                assertEquals(List.of(100L, 0L, 100000L, 800L), amounts);
                assertEquals(2, written.get());
                assertEquals(2000002, a.bag.getItem((short) 1).getItemId());
                assertEquals(9, a.bag.getItem((short) 1).getQuantity());
                assertEquals(2000001, b.bag.getItem((short) 1).getItemId());
                assertEquals(7, b.bag.getItem((short) 1).getQuantity());
                assertEquals(Long.MAX_VALUE - 99900, a.wallet.get());
                assertEquals(99280, b.wallet.get());
                verify(a.chr).updateSingleStat(org.gms.client.Stat.MESO, Long.MAX_VALUE - 99900);
                verify(b.chr).updateSingleStat(org.gms.client.Stat.MESO, 99280);
            }
        } catch (SQLException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    void bothConfirmSwapFullBagsAndApplyFeeExactlyOnce() {
        runExchange(false);
    }

    @Test
    void changedOfferAbortsBothSidesAndDoesNotWriteAReceipt() {
        runExchange(true);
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
