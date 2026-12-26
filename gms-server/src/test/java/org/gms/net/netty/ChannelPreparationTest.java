package org.gms.net.netty;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ChannelPreparationTest {
    @Test void failedAttemptCanRetryAndConcurrentListenersShareTheSuccess() throws Exception {
        var state = new ChannelPreparation.Once();
        var calls = new AtomicInteger();
        assertThrows(IllegalStateException.class,
                () -> state.run(() -> { throw new IllegalStateException(); }));
        try (var pool = Executors.newFixedThreadPool(4)) {
            var tasks = new ArrayList<Future<Integer>>();
            for (int i = 0; i < 16; i++) tasks.add(pool.submit(() -> state.run(calls::incrementAndGet)));
            for (var task : tasks) assertEquals(1, task.get().intValue());
        }
        assertEquals(1, calls.get());
    }

    @Test void independentChannelsDrainCompleteBatches() {
        assertEquals(0, ChannelPreparation.exercise(0));
        assertEquals(3 * ChannelOutbox.SLICE, ChannelPreparation.exercise(3));
        assertEquals(ChannelOutbox.SLICE, ChannelPreparation.exercise(1));
    }

    @Test void warmsShortWritesAndPressureHandoffsWithTheSameFrameBudget() {
        var result = ChannelPreparation.prime(2);
        assertEquals(2 * ChannelOutbox.SLICE, result.accepted());
        assertEquals(result.accepted(), result.written());
        assertEquals(24, result.flushes());
        assertEquals(ChannelOutbox.EARLY_PACKETS, result.peakPackets());
        assertEquals(0, result.queued());
        assertEquals(0, result.bytes());
        assertFalse(result.overloaded());
    }
}
