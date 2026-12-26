package org.gms.net.netty;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChannelPreparationTest {
    @Test void failedAttemptCanRetryAndConcurrentListenersShareTheSuccess() throws Exception {
        var state = new ChannelPreparation.Once();
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> state.run(() -> { throw new IllegalStateException(); }));
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(4)) {
            var tasks = new java.util.ArrayList<java.util.concurrent.Future<Integer>>();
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
}
