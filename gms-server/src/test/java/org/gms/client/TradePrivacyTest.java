package org.gms.client;

import io.netty.buffer.Unpooled;
import org.gms.net.opcodes.RecvOpcode;
import org.gms.net.packet.ByteBufInPacket;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TradePrivacyTest {
    @Test
    void redactBothFormsOfBirthdayWithoutConsumingAnAction() {
        short opcode = (short) RecvOpcode.PLAYER_INTERACTION.getValue();
        for (int length : new int[]{0, 6, 10}) {
            var body = Unpooled.buffer().writeShortLE(opcode).writeByte(14).writeZero(length);
            try {
                var p = new ByteBufInPacket(body);
                assertTrue(Client.containsTradeBirthday(p.readShort(), p));
                assertEquals(14, p.readByte());
                assertFalse(Client.containsTradeBirthday(opcode, p));
                assertEquals(length, p.available());
            } finally {
                body.release();
            }
        }
    }
}
