package org.gms.net.server.channel.handlers;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.constants.string.CharsetConstants;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.server.Trade;
import org.gms.server.maps.MapleMap;
import org.gms.server.maps.MiniGame;
import org.gms.util.ThreadLocalUtil;
import org.junit.jupiter.api.Test;

import static org.gms.net.server.channel.handlers.PlayerInteractionHandler.roomSpec;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MiniRoomSpecTest {
    private static void text(ByteBuf out, String value) {
        byte[] bytes = value.getBytes(CharsetConstants.getCharset(ThreadLocalUtil.getClientLang()));
        out.writeShortLE(bytes.length).writeBytes(bytes);
    }

    private static PlayerInteractionHandler.MiniRoomSpec read(int kind, int variant, String title, String password) {
        ByteBuf body = Unpooled.buffer();
        try {
            text(body, title);
            body.writeByte(password != null ? 1 : 0);
            if (password != null) text(body, password);
            body.writeByte(variant);
            return roomSpec(new ByteBufInPacket(body), kind);
        } finally {
            body.release();
        }
    }

    @Test
    void exactBoardIdsAndCardSizes() {
        for (int i = 0; i < 12; i++) {
            var spec = read(1, i, "room", null);
            assertEquals(4080000 + i, spec.itemId());
            assertEquals("", spec.password());
            assertEquals(0, spec.pairs());
        }
        int[] pairs = {6, 10, 15};
        for (int i = 0; i < pairs.length; i++) {
            var spec = read(2, i, "room", "locked");
            assertEquals(4080100, spec.itemId());
            assertEquals(pairs[i], spec.pairs());
            assertEquals("locked", spec.password());
        }
        assertNull(read(2, 3, "room", null));
        assertNull(read(1, 12, "room", null));
        assertNull(read(1, 255, "room", null));
        assertNull(read(3, 0, "room", null));
    }

    @Test
    void titleAndPasswordMustBePresentAndFitTheDialog() {
        assertNotNull(read(1, 0, "a".repeat(24), "b".repeat(12)));
        assertNull(read(1, 0, "a".repeat(25), null));
        assertNull(read(1, 0, "a", "b".repeat(13)));
        assertNull(read(1, 0, "a", ""));
        assertNull(read(1, 0, " ", null));
        assertNull(read(2, 1, "a\nb", null));
    }

    @Test
    void incompleteAndTrailingFieldsCannotOpenARoom() {
        ByteBuf body = Unpooled.buffer();
        try {
            for (byte[] data : new byte[][]{{}, {-1, -1}, {4, 0, 65}, {1, 0, 65, 1, 1},
                    {1, 0, 65, 2, 0}, {1, 0, 65, 0}, {1, 0, 65, 0, 1, 0}}) {
                body.clear().writeBytes(data);
                assertNull(roomSpec(new ByteBufInPacket(body), 1));
            }
        } finally {
            body.release();
        }
    }

    @Test
    void invitingSomeoneInAMiniGameOnlyClosesTheInvitersEmptyTrade() {
        Client client = mock(Client.class);
        Character player = mock(Character.class);
        Character peer = mock(Character.class);
        MapleMap map = mock(MapleMap.class);
        MiniGame game = mock(MiniGame.class);
        when(client.tryacquireClient()).thenReturn(true);
        when(client.getPlayer()).thenReturn(player);
        when(player.getId()).thenReturn(11);
        when(peer.getId()).thenReturn(22);
        when(player.getMap()).thenReturn(map);
        when(player.getTrade()).thenReturn(new Trade((byte) 0, player));
        when(map.getCharacterById(22)).thenReturn(peer);
        when(peer.getMiniGame()).thenReturn(game);
        ByteBuf body = Unpooled.buffer().writeByte(2).writeIntLE(22);
        try {
            new PlayerInteractionHandler().handlePacket(new ByteBufInPacket(body), client);
            verify(player).setTrade(null);
            verify(peer, never()).setTrade(any());
            verify(peer, never()).setMiniGame(any());
            verify(client).releaseClient();
        } finally {
            body.release();
        }
    }

    @Test
    void visitingARoomByObjectIdDoesNotAcceptAnIncomingTrade() {
        Client client = mock(Client.class);
        Character player = mock(Character.class);
        Trade invitation = mock(Trade.class);
        Trade partner = mock(Trade.class);
        when(client.tryacquireClient()).thenReturn(true);
        when(client.getPlayer()).thenReturn(player);
        when(player.getTrade()).thenReturn(invitation);
        when(invitation.getPartner()).thenReturn(partner);
        ByteBuf body = Unpooled.buffer().writeByte(4).writeIntLE(456).writeByte(0);
        try {
            new PlayerInteractionHandler().handlePacket(new ByteBufInPacket(body), client);
            verifyNoInteractions(partner);
            verify(player, never()).setTrade(any());
            verify(client).releaseClient();
        } finally {
            body.release();
        }
    }

    @Test
    void canceledInvitationCannotOpenOrReplaceATradeDuringVisit() {
        Client client = mock(Client.class);
        Character player = mock(Character.class);
        Trade invitation = mock(Trade.class);
        Trade partner = mock(Trade.class);
        when(client.tryacquireClient()).thenReturn(true);
        when(client.getPlayer()).thenReturn(player);
        when(player.getTrade()).thenReturn(invitation).thenReturn(null);
        when(invitation.getPartner()).thenReturn(partner);
        ByteBuf body = Unpooled.buffer().writeByte(4);
        try {
            new PlayerInteractionHandler().handlePacket(new ByteBufInPacket(body), client);
            verifyNoInteractions(partner);
            verify(player, never()).setTrade(any());
            verify(client).releaseClient();
        } finally {
            body.release();
        }
    }
}
