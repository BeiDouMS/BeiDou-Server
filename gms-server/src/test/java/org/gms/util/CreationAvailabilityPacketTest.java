package org.gms.util;

import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.OutPacket;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

@ExtendWith(OfflineGameContext.class)
class CreationAvailabilityPacketTest {
    @Test
    void trailerKeepsLegacyFieldsAndUsesCreateJobIds() {
        var p = OutPacket.create(SendOpcode.CHARLIST);
        p.writeByte(0);
        p.writeByte(0);
        p.writeByte(2);
        p.writeInt(6);
        PacketCreator.writeCreationAvailability(p, (1 << 5) | (1 << 13) | (1 << 22));
        assertArrayEquals(new byte[]{11, 0, 0, 0, 2, 6, 0, 0, 0, 'J', 'O', 'B', '1', 32, 32, 64, 0},
                p.getBytes());
    }

    @Test
    void explicitlyClosedIsNotAnAbsentTrailer() {
        var p = OutPacket.create(SendOpcode.DELETE_CHAR_RESPONSE);
        PacketCreator.writeCreationAvailability(p, 0);
        var wire = ByteBuffer.wrap(p.getBytes()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(15, wire.getShort());
        assertEquals(0x31424F4A, wire.getInt());
        assertEquals(0, wire.getInt());
        assertEquals(0, wire.remaining());
    }
}
