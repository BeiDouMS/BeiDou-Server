package org.gms.client;

import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;

@ExtendWith(OfflineGameContext.class)
class SoulPanelStatsTest {
    @Test
    void flatStatsChargeAndMagicUseOnlyTheServerDelta() {
        var stats = SoulPanelStats.delta(1, 2, 3, 4, 5, 6, 7, 11);
        assertEquals(8, stats.magic());
        var in = ByteBuffer.wrap(stats.packet().getBytes()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(0x176, in.getShort());
        assertEquals(0, in.getShort());
        assertEquals(0xB1, Byte.toUnsignedInt(in.get()));
        for (int value = 1; value <= 8; ++value) assertEquals(value, in.getInt());
        assertEquals(0, in.remaining());
    }

    @Test
    void clearingTheWeaponClearsAllEightFields() {
        var stats = SoulPanelStats.delta(0, 0, 0, 0, 0, 0, 0, 0);
        assertEquals(SoulPanelStats.NONE, stats);
        var in = ByteBuffer.wrap(stats.packet().getBytes()).order(ByteOrder.LITTLE_ENDIAN);
        in.position(5);
        for (int i = 0; i < 8; ++i) assertEquals(0, in.getInt());
        assertEquals(0, in.remaining());
    }
}
