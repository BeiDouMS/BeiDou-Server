package org.gms.server.maps;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BroadcastTimingTest {
    @Test void boundariesMonotonicAndInclusive() {
        for (int i = 0; i < 1024 + 16 * 128; i++) {
            long upper = BroadcastTiming.upper(i);
            assertEquals(i, BroadcastTiming.bin(upper));
            assertEquals(i + 1, BroadcastTiming.bin(upper + 1));
        }
        assertEquals(Long.MAX_VALUE, BroadcastTiming.upper(BroadcastTiming.bin(Long.MAX_VALUE)));
        assertThrows(IllegalArgumentException.class, () -> BroadcastTiming.bin(-1));
    }

    @Test void mergesActualCountsNotQuantilesAndKeepsPlanSeparate() {
        var a = new BroadcastTiming();
        var b = new BroadcastTiming();
        for (int i = 0; i < 98; i++) a.record(11, 1, 11);
        b.record(101_000_000, 1_000_000, 201_000_000);
        b.record(101_000_000, 1_000_000, 401_000_000);
        a.merge(b);
        assertEquals(100_000_000, a.quantile(99, false));
        assertEquals(200_000_000, a.quantile(99, true));
        assertTrue(a.metrics(100).contains("over100=1 over200=1"));
        assertThrows(AssertionError.class, () -> a.metrics(101));
        assertThrows(AssertionError.class, () -> b.record(0, 0, 1));
        assertThrows(AssertionError.class, () -> b.record(22, 11, 20));
        assertThrows(AssertionError.class, () -> b.record(11, 22, 33));
    }

    @Test void countersSpanMoreThanTwoBillionReceiptsAndClockCanWrap() {
        var a = new BroadcastTiming();
        a.record(Long.MAX_VALUE, Long.MAX_VALUE - 1, Long.MIN_VALUE + 1);
        for (int i = 0; i < 31; i++) a.merge(a);
        assertTrue(a.metrics(1L << 31).startsWith("samples=2147483648 "));
        assertEquals(2L, a.quantile(99, false));
        assertEquals(3L, a.quantile(99, true));
    }
}
