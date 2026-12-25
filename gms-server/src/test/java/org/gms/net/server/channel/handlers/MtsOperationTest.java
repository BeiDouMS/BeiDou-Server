package org.gms.net.server.channel.handlers;

import io.netty.buffer.Unpooled;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.net.packet.InPacket;
import org.gms.server.CashShop;
import org.gms.service.MtsInventorySettlement;
import org.gms.service.MtsPurchaseService;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.*;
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
    private static InPacket sale(int kind, int item, int original, int slot, int amount) {
        var wire = Unpooled.buffer().writeByte(kind).writeIntLE(item).writeZero(9);
        if (kind == 1) wire.writeZero(32);
        else wire.writeShortLE(original);
        wire.writeShortLE(1).writeByte('x').writeZero(kind == 1 ? 32 : 2);
        if (item == 2_070_000) wire.writeZero(8);
        wire.writeIntLE(slot).writeIntLE(amount).writeIntLE(1001);
        return new ByteBufInPacket(wire);
    }

    @Test void saleChecksFullWidthSlotAmountOriginalQuantityAndTemplateKind() {
        var normal = MTSHandler.readListing(sale(2, 4_000_000, 20, 1, 7));
        assertEquals(new MTSHandler.ListingRequest(4_000_000, (short) 1, (short) 20, (short) 7, 1001, false), normal);
        assertEquals(500, MTSHandler.readListing(sale(2, 2_070_000, 500, 1, 0)).quantity());
        assertTrue(MTSHandler.readListing(sale(1, 1_302_000, 1, 1, 0)).equipment());
        for (int invalid : new int[]{0, -1, 65537, 32768}) {
            assertNull(MTSHandler.readListing(sale(2, 4_000_000, 20, invalid, 1)));
            assertNull(MTSHandler.readListing(sale(2, 4_000_000, 20, 1, invalid)));
        }
        assertNull(MTSHandler.readListing(sale(2, 4_000_000, 1, 1, 2)));
        assertNull(MTSHandler.readListing(sale(2, 4_000_000, 0, 1, 1)));
        assertNull(MTSHandler.readListing(sale(1, 4_000_000, 1, 1, 1)));
        assertNull(MTSHandler.readListing(sale(2, 1_302_000, 1, 1, 1)));
        assertNull(MTSHandler.readListing(sale(2, 5_000_001, 1, 1, 1)));
        byte[] valid = sale(2, 4_000_000, 20, 1, 7).getBytes();
        for (int n = 0; n < valid.length; n++) {
            assertNull(MTSHandler.readListing(new ByteBufInPacket(Unpooled.wrappedBuffer(valid, 0, n))));
        }
    }

    @Test void listingUsesSettlementAndDisconnectsFrozenSessionWithoutSuccessPacket() {
        var player = mock(Character.class);
        var client = mock(Client.class);
        var shop = mock(CashShop.class);
        when(client.getPlayer()).thenReturn(player);
        when(client.isSessionActive()).thenReturn(true);
        when(player.getCashShop()).thenReturn(shop);
        when(shop.isMts()).thenReturn(true);
        when(player.requiresMerchantReload()).thenReturn(false, true);
        var data = Unpooled.buffer().writeByte(2).writeBytes(sale(2, 4_000_000, 20, 1, 7).getBytes());
        try (var service = mockStatic(MtsInventorySettlement.class)) {
            service.when(() -> MtsInventorySettlement.ordinary(4_000_000)).thenReturn(true);
            new MTSHandler().handlePacket(new ByteBufInPacket(data), client);
            service.verify(() -> MtsInventorySettlement.list(client, 4_000_000, 1, 20, 7, 1001));
            verify(client).closeSession();
            verify(client, never()).enableCSActions();
            verify(client, never()).sendPacket(any());
        }
    }
}
