package org.gms.server;

import org.gms.client.Character;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.net.packet.Packet;
import org.gms.net.server.coordinator.world.InviteCoordinator;
import org.gms.server.maps.MapleMap;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;

import java.awt.Point;

import static org.gms.net.server.coordinator.world.InviteCoordinator.InviteType.TRADE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TradeJoinTest {
    @Test
    void lateDeclineDoesNotCloseTheOtherPlayersNewRoom() {
        Character host = mock(Character.class);
        Character guest = mock(Character.class);
        Trade old = new Trade((byte) 0, host);
        Trade pending = new Trade((byte) 1, guest);
        pending.setPartner(old);
        old.setPartner(pending);
        when(host.getId()).thenReturn(11);
        when(guest.getId()).thenReturn(12);
        when(guest.getTrade()).thenReturn(pending);
        when(host.getTrade()).thenReturn(new Trade((byte) 0, host));
        Trade.declineTrade(guest);
        verify(host, never()).setTrade(null);
        verify(guest, never()).setTrade(null);
    }

    @Test
    void firstPacketAllowsImmediateConfirmationAndRepeatedConfirmDoesNotSettle() {
        Character host = mock(Character.class);
        Character guest = mock(Character.class);
        Trade a = new Trade((byte) 0, host);
        Trade b = new Trade((byte) 1, guest);
        MapleMap map = mock(MapleMap.class);
        when(host.isLoggedInWorld()).thenReturn(true);
        when(guest.isLoggedInWorld()).thenReturn(true);
        when(host.getMap()).thenReturn(map);
        when(guest.getMap()).thenReturn(map);
        when(host.getPosition()).thenReturn(new Point());
        when(guest.getPosition()).thenReturn(new Point());
        when(host.getId()).thenReturn(123456);
        when(guest.getId()).thenReturn(123457);
        when(host.getTrade()).thenReturn(a);
        when(guest.getTrade()).thenReturn(b);
        a.setPartner(b);
        b.setPartner(a);
        Packet room = mock(Packet.class);
        Packet joined = mock(Packet.class);
        assertTrue(InviteCoordinator.createInvite(TRADE, host, host.getId(), guest.getId()));
        try (var packets = mockStatic(PacketCreator.class)) {
            packets.when(() -> PacketCreator.getTradeStart(null, b, (byte) 1)).thenReturn(room);
            packets.when(() -> PacketCreator.getTradePartnerAdd(guest)).thenReturn(joined);
            doAnswer(call -> {
                assertTrue(a.isFullTrade());
                assertTrue(b.isFullTrade());
                Trade.completeTrade(guest);
                return null;
            }).when(guest).sendPacket(room);
            Trade.visitTrade(guest, host);
            verify(guest).sendPacket(room);
            verify(host).sendPacket(joined);
            Trade.completeTrade(guest);
            packets.verify(PacketCreator::getTradeConfirmation, times(1));
            Inventory bag = new Inventory(host, InventoryType.USE, (short) 1);
            when(host.getInventory(InventoryType.USE)).thenReturn(bag);
            when(guest.getInventory(InventoryType.USE)).thenReturn(bag);
            assertFalse(b.canAddItem(bag, (short) 1, (byte) 1));
            assertFalse(a.canAddItem(bag, (short) 1, (byte) 1));
            verify(host, never()).setTrade(null);
        } finally {
            InviteCoordinator.removeInvite(TRADE, guest.getId());
        }
    }
}
