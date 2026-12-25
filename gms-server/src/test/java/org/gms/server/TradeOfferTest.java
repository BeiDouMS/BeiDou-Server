package org.gms.server;

import org.gms.client.Character;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.TradeOffer;
import org.gms.client.inventory.Item;
import org.gms.net.packet.Packet;
import org.junit.jupiter.api.Test;

import org.gms.util.PacketCreator;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@org.junit.jupiter.api.extension.ExtendWith(org.gms.support.OfflineGameContext.class)
class TradeOfferTest {
    private final Character left = mock(Character.class);
    private final Character right = mock(Character.class);
    private final Trade sender = new Trade((byte) 0, left);
    private final Trade receiver = new Trade((byte) 1, right);

    TradeOfferTest() {
        when(left.getTrade()).thenReturn(sender);
        when(right.getTrade()).thenReturn(receiver);
        when(left.getId()).thenReturn(1);
        when(right.getId()).thenReturn(2);
        for (Character chr : new Character[]{left, right}) {
            Inventory bag = new Inventory(chr, InventoryType.USE, (short) 19);
            for (short i = 1; i <= 19; i++) bag.addItem(new Item(2000000, i, (short) 5));
            when(chr.getInventory(InventoryType.USE)).thenReturn(bag);
        }
        sender.setPartner(receiver);
        receiver.setPartner(sender);
    }

    private TradeOffer item(int slot) {
        return offer(left, slot, slot);
    }

    private TradeOffer offer(Character chr, int source, int target) {
        Inventory inv = chr.getInventory(InventoryType.USE);
        return TradeOffer.create(inv, inv.getItem((short) source), (short) 1, (byte) target);
    }

    @Test
    void requiresJoinedPeerAndDistinctSlots() {
        assertFalse(sender.addItem(item(1)));
        sender.setFullTrade(true);
        assertFalse(sender.addItem(item(1)));
        receiver.setFullTrade(true);
        assertFalse(sender.addItem(item(0)));
        assertNull(offer(left, 1, 0));
        assertNull(offer(left, 1, 19));
        assertFalse(sender.canAddItem(left.getInventory(InventoryType.USE), (short) 1, (byte) 19));
        try (var data = mockStatic(ItemInformationProvider.class)) {
            data.when(ItemInformationProvider::getInstance).thenReturn(mock(ItemInformationProvider.class));
            assertTrue(sender.addItem(item(1)));
            assertFalse(sender.addItem(offer(left, 1, 2))); // duplicate source
            assertFalse(sender.addItem(offer(left, 2, 1))); // duplicate target
            for (int i = 2; i <= 10; i++) assertTrue(sender.addItem(item(i)));
            assertFalse(sender.addItem(offer(left, 1, 11))); // 同一源格不能跨页重复报价
            assertFalse(sender.addItem(offer(left, 11, 10))); // 第二页首格已占用
            for (int i = 11; i <= 18; i++) assertTrue(sender.addItem(item(i)));
            assertFalse(sender.addItem(item(19)));
            assertEquals(18, sender.getItems().size());
        }
        when(left.getTrade()).thenReturn(null);
        assertFalse(receiver.addItem(offer(right, 1, 1)));
    }

    @Test
    void rejectStockReductionDuringCopyAndInvalidQuotedAmount() {
        Inventory bag = left.getInventory(InventoryType.USE);
        Item source = bag.getItem((short) 1);
        try (var transfer = mockStatic(InventoryTransfer.class)) {
            transfer.when(() -> InventoryTransfer.copy(source)).thenAnswer(call -> {
                Item copy = source.copy();
                source.setQuantity((short) 4);
                return copy;
            });
            assertNull(TradeOffer.create(bag, source, (short) 5, (byte) 1));
        }
        assertEquals(4, source.getQuantity());
        TradeOffer offer = TradeOffer.create(bag, source, (short) 4, (byte) 1);
        assertNotNull(offer);
        offer.item().setQuantity((short) 0);
        assertFalse(offer.current());
    }

    private void verifyFrozenOffers(Character first) {
        sender.setFullTrade(true);
        receiver.setFullTrade(true);
        when(left.getMeso()).thenReturn(50L);
        when(right.getMeso()).thenReturn(50L);
        try (var packets = mockStatic(PacketCreator.class)) {
            Trade.completeTrade(first);
            Trade.completeTrade(first);
            assertFalse(sender.addItem(item(1)));
            assertFalse(receiver.addItem(offer(right, 18, 18)));
            sender.setMeso(1);
            receiver.setMeso(1);
            packets.verify(PacketCreator::getTradeConfirmation, times(1));
            packets.verify(() -> PacketCreator.getTradeMesoSet(anyByte(), anyLong()), never());
            packets.verify(() -> PacketCreator.getTradeItemAdd(anyByte(), any()), never());
            verify(left, never()).settleTrade(anyLong(), anyLong(), any());
            verify(right, never()).settleTrade(anyLong(), anyLong(), any());
            assertTrue(sender.getItems().isEmpty());
            assertTrue(receiver.getItems().isEmpty());
        }
    }

    @Test
    void firstConfirmationFreezesBothSidesAndDuplicateCannotSettle() {
        verifyFrozenOffers(left);
    }

    @Test
    void guestConfirmationAlsoFreezesBothSides() {
        verifyFrozenOffers(right);
    }

    @Test
    void itemAndMoneyNotificationsAreSerializedWithTheFirstConfirmation() {
        sender.setFullTrade(true);
        receiver.setFullTrade(true);
        when(right.getMeso()).thenReturn(10L);
        Packet packet = mock(Packet.class);
        try (var packets = mockStatic(PacketCreator.class)) {
            packets.when(() -> PacketCreator.getTradeItemAdd(anyByte(), any())).thenReturn(packet);
            packets.when(() -> PacketCreator.getTradeMesoSet(anyByte(), anyLong())).thenReturn(packet);
            packets.when(PacketCreator::getTradeConfirmation).thenReturn(packet);
            for (Character side : new Character[]{left, right}) {
                doAnswer(call -> {
                    assertTrue(Thread.holdsLock(sender));
                    return null;
                }).when(side).sendPacket(packet);
            }
            assertTrue(receiver.addItem(offer(right, 1, 18)));
            receiver.setMeso(10);
            Trade.completeTrade(right, new Trade.Confirmation(1 << 17, 0, 10, 0));
            verify(left, times(3)).sendPacket(packet);
            verify(right, times(2)).sendPacket(packet);
        }
    }

    @Test
    void sumIsCheckedBeforeTakingAdditionalMoney() {
        sender.setFullTrade(true);
        receiver.setFullTrade(true);
        when(left.getMeso()).thenReturn(Long.MAX_VALUE);
        try (var packets = mockStatic(PacketCreator.class); var config = mockStatic(org.gms.config.GameConfig.class)) {
            sender.setMeso(Long.MAX_VALUE - 1);
            sender.setMeso(1);
            sender.setMeso(1);
            packets.verify(() -> PacketCreator.getTradeMesoSet((byte) 0, Long.MAX_VALUE), times(1));
            packets.verify(() -> PacketCreator.getTradeMesoSet((byte) 1, Long.MAX_VALUE), times(1));
            Trade.cancelTrade(left, Trade.TradeResult.PARTNER_CANCEL);
        }
        verify(left, never()).settleShop(anyLong(), any());
        verify(left, never()).gainMeso(anyLong(), anyBoolean(), anyBoolean(), anyBoolean());
    }
}
