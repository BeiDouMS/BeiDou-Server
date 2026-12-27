package org.gms.server.maps;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SplitTimingTest {
    @Test void plannedWindowsIncludeEverySequenceAndTheShortFinalBucket() {
        assertEquals(30_000, SplitTiming.boundary(1, 1000, 1, 1_861_000));
        assertEquals(1_860_000, SplitTiming.boundary(62, 1000, 1, 1_861_000));
        assertEquals(1_861_000, SplitTiming.boundary(63, 1000, 1, 1_861_000));
        assertEquals(35, SplitTiming.boundary(1, 8, 7, 48));
        assertEquals(48, SplitTiming.boundary(2, 8, 7, 48));
    }

    @Test void onTimeCastsAreValidEvenAmongTheSlowestReplies() {
        assertEquals("lagP50ms=0.000 lagP95ms=1.000 lagP99ms=1.000",
                MapleMapSustainedCombatTest.Metrics.dispatchLag(new long[]{2_000_000, 0, 1_000_000, 0}));
        assertThrows(AssertionError.class,
                () -> MapleMapSustainedCombatTest.Metrics.dispatchLag(new long[]{0, -1}));
        assertThrows(AssertionError.class,
                () -> MapleMapSustainedCombatTest.Metrics.percentiles("clientWrite", new long[]{1, 0}));
    }

    @Test void percentilesDoNotReorderCorrelatedSamples() {
        var values = new long[101];
        for (int i = 0; i < values.length; i++) values[i] = (101L - i) * 1_000_000;
        assertEquals(100, SplitTiming.p99(values, 0, 100));
        assertEquals(1, SplitTiming.p99(values, 100, 101));
        assertEquals(101_000_000, values[0]);
    }
}
