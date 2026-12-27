package org.gms.util;

import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.OutPacket;
import org.gms.net.server.PlayerCoolDownValueHolder;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PacketCreatorCooldownTest {
    private static final long NOW = 1_700_000_000_000L;
    private static final int HERO = 1141500;

    private static ByteBuffer packet(PlayerCoolDownValueHolder... timers) {
        var out = OutPacket.create(SendOpcode.SET_FIELD);
        PacketCreator.addLoginCooldowns(out, List.of(timers), NOW);
        var bytes = ByteBuffer.wrap(out.getBytes()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(SendOpcode.SET_FIELD.getValue(), Short.toUnsignedInt(bytes.getShort()));
        assertEquals(timers.length, bytes.getShort());
        assertEquals(timers.length * 6, bytes.remaining());
        return bytes;
    }

    @Test void loginKeepsTheFinalFractionWithoutChangingTheStoredDeadline() {
        long[] remaining = {-1, 0, 1, 999, 1000, 1001, 359_999, 360_000};
        int[] seconds = {0, 0, 1, 1, 1, 2, 360, 360};
        for (int i = 0; i < remaining.length; i++) {
            var row = new PlayerCoolDownValueHolder(HERO, NOW - 360_000 + remaining[i], 360_000);
            var bytes = packet(row);
            assertEquals(HERO, bytes.getInt());
            assertEquals(seconds[i], bytes.getShort(), "remaining ms " + remaining[i]);
            assertEquals(NOW + remaining[i], row.startTime + row.length);
        }
    }

    @Test void signedSecondsStayBoundedAndBattleshipRetainsItsOriginalEncoding() {
        var bytes = packet(new PlayerCoolDownValueHolder(HERO, NOW, Long.MAX_VALUE),
                new PlayerCoolDownValueHolder(5221999, 0, Long.MAX_VALUE),
                new PlayerCoolDownValueHolder(5221006, NOW - 10, 1011));
        assertEquals(HERO, bytes.getInt());
        assertEquals(Short.MAX_VALUE, bytes.getShort());
        assertEquals(5221999, bytes.getInt());
        assertEquals((short) ((int) (Long.MAX_VALUE - NOW) / 1000), bytes.getShort());
        assertEquals(5221006, bytes.getInt());
        assertEquals(2, bytes.getShort());
        assertFalse(bytes.hasRemaining());
    }

    @Test void noCooldownsLeaveAnEmptySection() {
        assertFalse(packet().hasRemaining());
    }
}
