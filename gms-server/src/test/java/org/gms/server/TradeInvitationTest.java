package org.gms.server;

import io.netty.buffer.Unpooled;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.net.server.channel.handlers.PlayerInteractionHandler;
import org.gms.net.server.coordinator.world.InviteCoordinator;
import org.gms.server.maps.MapleMap;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.awt.Point;
import java.util.concurrent.atomic.AtomicReference;

import static org.gms.net.server.coordinator.world.InviteCoordinator.InviteType.TRADE;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TradeInvitationTest {
    private final MapleMap map = mock(MapleMap.class);
    private final Character host = player(9123402);
    private final Character guest = player(9123401);
    private final Character other = player(9123403);

    private Character player(int id) {
        Character chr = mock(Character.class);
        AtomicReference<Trade> trade = new AtomicReference<>();
        when(chr.getId()).thenReturn(id);
        when(chr.isLoggedInWorld()).thenReturn(true);
        when(chr.getMap()).thenReturn(map);
        when(chr.getPosition()).thenReturn(new Point());
        when(map.getCharacterById(id)).thenReturn(chr);
        when(chr.getTrade()).thenAnswer(call -> trade.get());
        doAnswer(call -> {
            trade.set(call.getArgument(0));
            return null;
        }).when(chr).setTrade(nullable(Trade.class));
        return chr;
    }

    @AfterEach
    void clearInvites() {
        for (Character chr : new Character[]{host, guest, other}) {
            InviteCoordinator.removeInvite(TRADE, chr.getId());
        }
    }

    private void invite(int id) {
        Client client = mock(Client.class);
        when(client.getPlayer()).thenReturn(host);
        when(client.tryacquireClient()).thenReturn(true);
        var body = Unpooled.buffer().writeByte(2).writeIntLE(id);
        try {
            Trade.startTrade(host);
            new PlayerInteractionHandler().handlePacket(new ByteBufInPacket(body), client);
            verify(client).releaseClient();
        } finally {
            body.release();
        }
    }

    @Test
    void acceptRechecksSenderSessionRangeAndTransitionBeforeSendingRoom() {
        try (var packets = mockStatic(PacketCreator.class)) {
            invite(guest.getId());
            when(host.isLoggedInWorld()).thenReturn(false);
            Trade.visitTrade(guest, host);
            assertNull(guest.getTrade());
            assertNull(host.getTrade());
            when(host.isLoggedInWorld()).thenReturn(true);
            invite(guest.getId());
            when(guest.getPosition()).thenReturn(new Point(640, 0));
            Trade.visitTrade(guest, host);
            assertNull(guest.getTrade());
            assertNull(host.getTrade());
            when(guest.getPosition()).thenReturn(new Point());
            invite(guest.getId());
            when(guest.isChangingMaps()).thenReturn(true);
            Trade.visitTrade(guest, host);
            assertNull(guest.getTrade());
            assertNull(host.getTrade());
            packets.verify(() -> PacketCreator.getTradePartnerAdd(guest), never());
        }
    }

    @Test
    void missingSelfTooFarAndLeavingCannotStrandAnEmptyTrade() {
        invite(-1);
        assertNull(host.getTrade());
        invite(host.getId());
        assertNull(host.getTrade());
        when(guest.getPosition()).thenReturn(new Point(640, 0));
        invite(guest.getId());
        assertNull(host.getTrade());
        when(guest.getPosition()).thenReturn(new Point());
        when(guest.isChangingMaps()).thenReturn(true);
        invite(guest.getId());
        assertNull(host.getTrade());
        when(guest.isChangingMaps()).thenReturn(false);
        when(guest.isAwayFromWorld()).thenReturn(true);
        invite(guest.getId());
        assertNull(host.getTrade());
        assertNull(guest.getTrade());
        assertFalse(InviteCoordinator.hasInvite(TRADE, guest.getId()));
    }

    @Test
    void pendingPairExpiresOnTheOriginalCoordinatorSchedule() {
        try (var packets = mockStatic(PacketCreator.class)) {
            invite(guest.getId());
            assertTrue(InviteCoordinator.hasInvite(TRADE, guest.getId()));
            for (int i = 0; i < 6; i++) InviteCoordinator.runTimeoutSchedule();
            assertSame(host.getTrade(), guest.getTrade().getPartner());
            InviteCoordinator.runTimeoutSchedule();
            assertNull(guest.getTrade());
            assertNull(host.getTrade());
            assertFalse(InviteCoordinator.hasInvite(TRADE, guest.getId()));
            packets.verify(() -> PacketCreator.getTradeResult((byte) 0, (byte) 1));
            packets.verify(() -> PacketCreator.getTradeResult((byte) 1, (byte) 1));
        }
    }

    @Test
    void secondInviteCannotReplaceAPendingPairOrCancelItOnFailure() {
        try (var packets = mockStatic(PacketCreator.class)) {
            invite(guest.getId());
            Trade first = host.getTrade();
            invite(other.getId());
            Trade.inviteTrade(host, other);
            invite(-1);
            Trade.rejectEmptyInvite(first, Trade.TradeResult.UNSUCCESSFUL);
            assertSame(first, host.getTrade());
            assertSame(guest.getTrade(), first.getPartner());
            assertNull(other.getTrade());
            assertTrue(InviteCoordinator.hasInvite(TRADE, guest.getId()));
            assertFalse(InviteCoordinator.hasInvite(TRADE, other.getId()));
        }
    }

    @Test
    void declineOrDisconnectReleasesBothSidesAndAllowsTheSamePairToReenter() {
        try (var packets = mockStatic(PacketCreator.class)) {
            invite(guest.getId());
            Trade.declineTrade(guest);
            assertNull(host.getTrade());
            assertNull(guest.getTrade());
            assertFalse(InviteCoordinator.hasInvite(TRADE, guest.getId()));
            invite(guest.getId());
            InviteCoordinator.removePlayerIncomingInvites(guest.getId());
            Trade.cancelTrade(guest, Trade.TradeResult.PARTNER_CANCEL);
            assertNull(host.getTrade());
            assertNull(guest.getTrade());
            invite(guest.getId());
            assertTrue(InviteCoordinator.hasInvite(TRADE, guest.getId()));
            Trade.cancelTrade(host, Trade.TradeResult.UNSUCCESSFUL_ANOTHER_MAP);
            assertNull(host.getTrade());
            assertNull(guest.getTrade());
            assertFalse(InviteCoordinator.hasInvite(TRADE, guest.getId()));
        }
    }

    @Test
    void expiredCallbackCannotCloseAnAcceptedOrReplacementRoom() {
        try (var packets = mockStatic(PacketCreator.class);
             var coordinator = mockStatic(InviteCoordinator.class, CALLS_REAL_METHODS)) {
            AtomicReference<Runnable> timeout = new AtomicReference<>();
            int targetId = guest.getId();
            coordinator.when(() -> InviteCoordinator.createTradeInvite(eq(host), eq(targetId), any()))
                    .thenAnswer(call -> {
                        timeout.set(call.getArgument(2));
                        return call.callRealMethod();
                    });
            invite(guest.getId());
            Runnable stale = timeout.get();
            assertNotNull(stale);
            Trade first = host.getTrade();
            Trade.visitTrade(guest, host);
            stale.run();
            Trade.declineTrade(guest);
            assertTrue(first.isFullTrade());
            assertSame(first, host.getTrade());
            assertTrue(guest.getTrade().isFullTrade());
            Trade.cancelTrade(host, Trade.TradeResult.PARTNER_CANCEL);
            invite(guest.getId());
            Trade next = host.getTrade();
            stale.run();
            assertNotSame(first, next);
            assertSame(next, host.getTrade());
            assertSame(next.getPartner(), guest.getTrade());
            assertTrue(InviteCoordinator.hasInvite(TRADE, guest.getId()));
        }
    }
}
