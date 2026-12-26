package org.gms.util;

import org.gms.net.opcodes.SendOpcode;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterStats;
import org.gms.server.life.OverrideMonsterStats;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BossGaugeWireTest {
    private ByteBuffer payload(long current, long max) {
        byte[] wire = PacketCreator.showBossHP(8800000, current, max, (byte) 4, (byte) 2).getBytes();
        ByteBuffer b = ByteBuffer.wrap(wire).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(SendOpcode.FIELD_EFFECT.getValue(), b.getShort());
        assertEquals(5, b.get());
        assertEquals(8800000, b.getInt());
        return b;
    }

    @Test void mapOverrideWinsOverTemplateAndDeathClears() {
        var base = new MonsterStats();
        base.setHp(1500);
        var boss = new Monster(8800000, base);
        boss.setOverrideStats(new OverrideMonsterStats(14000, 1, 0));
        boss.addHp(-3000);
        var b = ByteBuffer.wrap(boss.makeBossHPBarPacket().getBytes()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(11000, b.getInt(7));
        assertEquals(14000, b.getInt(11));
        boss.addHp(-11000);
        b = ByteBuffer.wrap(boss.makeBossHPBarPacket().getBytes()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(0, b.getInt(7));
    }

    @Test void normalPacketHasOriginalLengthAndColors() {
        var b = payload(123, 456);
        assertEquals(123, b.getInt());
        assertEquals(456, b.getInt());
        assertEquals(4, b.get());
        assertEquals(2, b.get());
        assertEquals(0, b.remaining());
    }

    @Test void hugeGaugeKeepsPrefixAndExactTail() {
        for (long max : new long[]{2147483648L, 9100000000L, Long.MAX_VALUE}) {
            for (long cur : new long[]{0, 1, max / 2, max - 1, max}) {
                var b = payload(cur, max);
                int shown = b.getInt();
                assertEquals(Integer.MAX_VALUE, b.getInt());
                if (cur == 0) assertEquals(0, shown);
                else if (cur == max) assertEquals(Integer.MAX_VALUE, shown);
                else assertTrue(shown > 0 && shown < Integer.MAX_VALUE);
                if (cur == max / 2) assertEquals(Integer.MAX_VALUE / 2, shown, 1);
                assertEquals(4, b.get());
                assertEquals(2, b.get());
                assertEquals(0x34365048, b.getInt());
                assertEquals(cur, b.getLong());
                assertEquals(max, b.getLong());
                assertEquals(0, b.remaining());
            }
        }
    }
}
