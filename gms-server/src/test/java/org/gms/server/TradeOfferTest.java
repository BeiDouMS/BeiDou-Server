package org.gms.server;

import org.gms.client.Character;
import org.gms.client.inventory.Item;
import org.junit.jupiter.api.Test;

import org.gms.util.PacketCreator;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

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
        sender.setPartner(receiver);
        receiver.setPartner(sender);
    }

    private Item item(int slot) {
        return new Item(2000000, (short) slot, (short) 1);
    }

    @Test
    void requiresJoinedPeerAndDistinctSlots() {
        assertFalse(sender.addItem(item(1)));
        sender.setFullTrade(true);
        assertFalse(sender.addItem(item(1)));
        receiver.setFullTrade(true);
        assertFalse(sender.addItem(item(0)));
        assertFalse(sender.addItem(item(10)));
        assertTrue(sender.addItem(item(1)));
        assertFalse(sender.addItem(item(1)));
        for (int i = 2; i <= 9; i++) assertTrue(sender.addItem(item(i)));
        assertEquals(9, sender.getItems().size());
        when(left.getTrade()).thenReturn(null);
        assertFalse(receiver.addItem(item(1)));
    }

    @Test
    void confirmationFreezesOnlyTheConfirmingPlayer() {
        sender.setFullTrade(true);
        receiver.setFullTrade(true);
        Trade.completeTrade(left);
        sender.setMeso(1);
        verify(left, never()).settleShop(anyLong(), any());
        assertFalse(sender.addItem(item(1)));
        assertTrue(receiver.addItem(item(1)));
        Trade.completeTrade(left);
        assertEquals(1, receiver.getItems().size());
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
