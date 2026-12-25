package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.net.packet.InPacket;
import org.gms.server.CashShop;
import org.gms.service.MtsPurchaseService;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class MtsOperationTest {
    @Test
    void directAndCartUseTheSameSettlementWithDifferentOrigin() {
        var handler = new MTSHandler();
        var client = mock(Client.class);
        var player = mock(Character.class);
        var shop = mock(CashShop.class);
        when(client.getPlayer()).thenReturn(player);
        when(player.getCashShop()).thenReturn(shop);
        when(shop.isMts()).thenReturn(true);
        try (var service = mockStatic(MtsPurchaseService.class)) {
            for (byte op : new byte[]{16, 17}) {
                var packet = mock(InPacket.class);
                when(packet.available()).thenReturn(5, 4);
                when(packet.readByte()).thenReturn(op);
                when(packet.readInt()).thenReturn(77);
                handler.handlePacket(packet, client);
                service.verify(() -> MtsPurchaseService.purchase(client, 77, op == 17));
                verify(packet).readInt();
            }
            service.verifyNoMoreInteractions();
        }
        verify(shop, never()).gainCash(anyInt(), anyInt());
        verify(client, never()).enableCSActions();
    }

    @Test
    void rejectWrongScreenFrozenPlayerAndShortPayloadBeforeSettlement() {
        var handler = new MTSHandler();
        var client = mock(Client.class);
        var player = mock(Character.class);
        var shop = mock(CashShop.class);
        var packet = mock(InPacket.class);
        when(client.getPlayer()).thenReturn(player);
        when(player.getCashShop()).thenReturn(shop);
        when(shop.isMts()).thenReturn(false, true, true);
        when(player.requiresMerchantReload()).thenReturn(true, false);
        when(packet.available()).thenReturn(4, 3);
        when(packet.readByte()).thenReturn((byte) 16);
        try (var service = mockStatic(MtsPurchaseService.class)) {
            for (int i = 0; i < 3; i++) handler.handlePacket(packet, client);
            service.verifyNoInteractions();
            verify(packet).readByte();
            verify(packet, never()).readInt();
        }
    }
}
