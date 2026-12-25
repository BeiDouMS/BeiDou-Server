package org.gms.server.maps;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.net.packet.Packet;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MiniGameRoundTest {
    static final class Room {
        final Character owner = mock(Character.class);
        final Character visitor = mock(Character.class);
        final MapleMap map = mock(MapleMap.class);
        final MiniGame game;
        final List<byte[]> sent = new ArrayList<>();

        Room(int pairs) {
            Client host = mock(Client.class);
            Client guest = mock(Client.class);
            when(owner.isLoggedInWorld()).thenReturn(true);
            when(visitor.isLoggedInWorld()).thenReturn(true);
            when(owner.getMap()).thenReturn(map);
            when(visitor.getMap()).thenReturn(map);
            when(owner.getClient()).thenReturn(host);
            when(visitor.getClient()).thenReturn(guest);
            when(guest.getPlayer()).thenReturn(visitor);
            when(visitor.getId()).thenReturn(2);
            game = new MiniGame(owner, "test", "");
            when(owner.getMiniGame()).thenReturn(game);
            when(map.getMapObject(0)).thenReturn(game);
            var seat = new AtomicReference<MiniGame>();
            when(visitor.getMiniGame()).thenAnswer(i -> seat.get());
            doAnswer(i -> { seat.set(i.getArgument(0)); return null; }).when(visitor).setMiniGame(any());
            game.setMatchesToWin(pairs);
            game.setGameType(pairs == 0 ? MiniGame.MiniGameType.OMOK : MiniGame.MiniGameType.MATCH_CARD);
            // 建房外观依赖装备资源。仅替换这一步，开局、落子和翻牌使用实际协议。
            try (var ignored = mockStatic(PacketCreator.class)) {
                assertTrue(game.join(visitor));
                assertFalse(game.join(visitor));
            }
            doAnswer(i -> {
                byte[] bytes = i.<Packet>getArgument(0).getBytes();
                sent.add(Arrays.copyOfRange(bytes, 2, bytes.length));
                return null;
            }).when(host).sendPacket(any(Packet.class));
        }

        void start() {
            game.ready(visitor, true);
            game.start(owner);
            assertTrue(game.isMatchInProgress());
        }

        byte[] last() {
            return sent.getLast();
        }
    }

    @Test
    void staleMapReferenceOrDisconnectWhileJoiningCannotOccupyASeat() {
        Room r = new Room(0);
        r.game.removeVisitor(false, r.visitor);
        when(r.owner.isLoggedInWorld()).thenReturn(false);
        assertFalse(r.game.join(r.visitor));
        when(r.owner.isLoggedInWorld()).thenReturn(true);
        when(r.owner.isChangingMaps()).thenReturn(true);
        assertFalse(r.game.join(r.visitor));
        when(r.owner.isChangingMaps()).thenReturn(false);
        when(r.visitor.isChangingMaps()).thenReturn(true);
        assertFalse(r.game.join(r.visitor));
        when(r.visitor.isChangingMaps()).thenReturn(false);
        when(r.visitor.isLoggedInWorld()).thenReturn(true, false);
        assertFalse(r.game.join(r.visitor));
        assertNull(r.visitor.getMiniGame());
        assertTrue(r.game.hasFreeSlot());
        when(r.visitor.isLoggedInWorld()).thenReturn(true);
        try (var ignored = mockStatic(PacketCreator.class)) {
            assertTrue(r.game.join(r.visitor));
        }
    }

    @Test
    void onlyReadyVisitorAndOwnerCanStartAndActiveGameCannotKick() {
        Room r = new Room(0);
        r.game.ready(r.owner, true);
        r.game.start(r.owner);
        r.game.ready(r.visitor, true);
        r.game.start(r.visitor);
        r.game.ready(r.visitor, false);
        r.game.start(r.owner);
        assertFalse(r.game.isMatchInProgress());
        r.start();
        r.game.expel(r.owner);
        assertSame(r.visitor, r.game.getVisitor());
        assertArrayEquals(new byte[]{0x3d, 1}, r.last());
    }

    @Test
    void boundedBoardEnforcesTurnsAndCoversRightmostColumn() {
        Room r = new Room(0);
        r.start();
        int before = r.sent.size();
        r.game.setPiece(15, 0, 1, r.visitor);
        r.game.setPiece(-1, 1, 1, r.visitor);
        r.game.setPiece(0, 0, 2, r.visitor);
        r.game.setPiece(0, 0, 2, r.owner);
        r.game.skipTurn(r.owner);
        assertEquals(before, r.sent.size());
        for (int y = 10; y < 15; y++) {
            r.game.setPiece(14, y, 1, r.visitor);
            if (y < 14) {
                assertArrayEquals(new byte[]{0x40, 14, 0, 0, 0, (byte) y, 0, 0, 0, 1}, r.last());
                r.game.setPiece(14, y, 2, r.owner);
                r.game.skipTurn(r.owner);
                assertArrayEquals(new byte[]{0x3f, 1}, r.last());
            }
        }
        assertFalse(r.game.isMatchInProgress());
        verify(r.owner).setMiniGamePoints(r.visitor, 2, true);
        assertEquals(0, r.game.getLoser());
        r.start();
        r.game.setPiece(14, 14, 1, r.owner);
        assertEquals(0x40, r.last()[0]);
    }

    @Test
    void bothDiagonalsAndHorizontalWinWithoutWrapping() {
        for (int dy : new int[]{0, 1, -1}) {
            Room r = new Room(0);
            r.start();
            for (int x = 0; x < 5; x++) {
                r.game.setPiece(x, 7 + dy * x, 1, r.visitor);
                r.game.skipTurn(r.owner);
            }
            assertFalse(r.game.isMatchInProgress());
            verify(r.owner).setMiniGamePoints(r.visitor, 2, true);
        }
    }

    @Test
    void onlyOpponentCanDeclinePendingDrawAndGiveUpSettlesOnce() {
        Room r = new Room(0);
        r.start();
        r.game.answerTie(r.owner, 1);
        r.game.requestTie(r.visitor);
        r.game.answerTie(r.visitor, 1);
        assertTrue(r.game.isMatchInProgress());
        r.game.answerTie(r.owner, 0);
        r.game.giveUp(r.visitor);
        r.game.giveUp(r.owner);
        verify(r.owner).setMiniGamePoints(r.visitor, 1, true);
        verify(r.owner, never()).setMiniGamePoints(r.visitor, 2, true);
        assertFalse(r.game.isMatchInProgress());
    }

    @Test
    void cardDeckRequiresDistinctUnmatchedSlotsAndCorrectTurn() {
        for (int pairs : new int[]{6, 10, 15}) {
            Room r = new Room(pairs);
            r.start();
            assertEquals(3 + 8 * pairs, r.last().length);
            assertEquals(2 * pairs, r.last()[2]);
            int before = r.sent.size();
            r.game.selectCard(r.visitor, 0, 0);
            r.game.selectCard(r.visitor, 1, 2 * pairs);
            r.game.selectCard(r.owner, 1, 1);
            r.game.skipTurn(r.visitor);
            assertEquals(before, r.sent.size());
            for (int face = 0; face < pairs; face++) {
                int first = -1, second = -1;
                for (int i = 0; i < pairs * 2; i++) {
                    if (r.game.getCardId(i) != face) continue;
                    if (first == -1) first = i;
                    else second = i;
                }
                assertTrue(first >= 0 && second > first);
                r.game.selectCard(r.visitor, 1, first);
                assertArrayEquals(new byte[]{0x44, 1, (byte) first}, r.last());
                r.game.selectCard(r.visitor, 0, first);
                r.game.selectCard(r.owner, 0, second);
                r.game.selectCard(r.visitor, 0, second);
                if (face + 1 < pairs) {
                    assertArrayEquals(new byte[]{0x44, 0, (byte) second, (byte) first, 3}, r.last());
                    int count = r.sent.size();
                    r.game.selectCard(r.visitor, 1, first);
                    assertEquals(count, r.sent.size());
                }
            }
            assertFalse(r.game.isMatchInProgress());
            verify(r.owner).setMiniGamePoints(r.visitor, 2, false);
        }
    }

    @Test
    void missedCardHandsTurnToPeerAndForfeitResetsFirstFlip() {
        Room r = new Room(6);
        r.start();
        int other = r.game.getCardId(0) == r.game.getCardId(1) ? 2 : 1;
        r.game.selectCard(r.visitor, 1, 0);
        r.game.selectCard(r.visitor, 0, other);
        assertArrayEquals(new byte[]{0x44, 0, (byte) other, 0, 1}, r.last());
        r.game.selectCard(r.owner, 1, 0);
        r.game.giveUp(r.owner);
        r.start();
        int count = r.sent.size();
        r.game.selectCard(r.owner, 0, other);
        assertEquals(count, r.sent.size());
    }

    @Test
    void disconnectSettlesOnceAndClosedRoomCannotBeReused() {
        Room r = new Room(0);
        r.start();
        r.game.closeRoom(true);
        r.game.closeRoom(true);
        verify(r.owner).setMiniGamePoints(r.visitor, 2, true);
        verify(r.map).removeMapObject(r.game);
        verify(r.visitor).setMiniGame(null);
        assertFalse(r.game.join(r.visitor));
        assertFalse(r.game.hasFreeSlot());
    }

    @Test
    void visitorDisconnectAwardsOnlyOwnerAndDoesNotCloseTheRoom() {
        Room r = new Room(6);
        r.start();
        r.game.removeVisitor(false, r.visitor);
        r.game.removeVisitor(false, r.visitor);
        verify(r.owner).setMiniGamePoints(r.visitor, 1, false);
        assertTrue(r.game.hasFreeSlot());
        assertFalse(r.game.isMatchInProgress());
        assertNull(r.visitor.getMiniGame());
    }

    @Test
    void deferredExitIsCancelableAndOnlyOccursAtSettlement() {
        Room r = new Room(0);
        doCallRealMethod().when(r.visitor).closeMiniGame(true);
        r.start();
        r.game.setQuitAfterGame(r.visitor, true);
        r.game.setQuitAfterGame(r.visitor, false);
        r.game.giveUp(r.owner);
        assertSame(r.visitor, r.game.getVisitor());
        r.start();
        r.game.setQuitAfterGame(r.visitor, true);
        assertSame(r.visitor, r.game.getVisitor());
        r.game.giveUp(r.owner);
        verify(r.owner, times(2)).setMiniGamePoints(r.visitor, 2, true);
        assertTrue(r.game.hasFreeSlot());
        verify(r.visitor).closeMiniGame(true);
    }
}
