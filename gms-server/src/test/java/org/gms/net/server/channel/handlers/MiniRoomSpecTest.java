package org.gms.net.server.channel.handlers;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.gms.constants.string.CharsetConstants;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.util.ThreadLocalUtil;
import org.junit.jupiter.api.Test;

import static org.gms.net.server.channel.handlers.PlayerInteractionHandler.roomSpec;
import static org.junit.jupiter.api.Assertions.*;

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
}
