package org.gms.net.netty;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.embedded.EmbeddedChannel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    @Test @Timeout(10)
    void virtualListenerNeverNeedsAnotherCarrierWhileHoldingTheListenerMonitor() throws Exception {
        var state = new ChannelPreparation.Once();
        int budget = 512 * ChannelOutbox.SLICE;
        try (var virtual = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = virtual.submit(() -> {
                synchronized (state) {
                    return state.prepare(() -> budget, () -> { throw new AssertionError(); });
                }
            });
            assertEquals(budget, first.get(3, TimeUnit.SECONDS).intValue());
            assertEquals(budget, state.prepare(() -> -1, () -> -2));
        }
    }

    @Test @Timeout(10)
    void virtualListenerDoesNotBlockAnExistingPlatformHandoff() throws Exception {
        var state = new ChannelPreparation.Once();
        var entered = new CountDownLatch(1);
        var release = new Semaphore(0);
        try (var platform = Executors.newSingleThreadExecutor();
             var virtual = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = platform.submit(() -> state.prepare(() -> -1, () -> {
                entered.countDown();
                release.acquireUninterruptibly();
                return 42;
            }));
            try {
                assertTrue(entered.await(3, TimeUnit.SECONDS));
                var second = virtual.submit(() -> {
                    synchronized (state) {
                        return state.prepare(() -> 41, () -> -2);
                    }
                });
                assertEquals(41, second.get(3, TimeUnit.SECONDS).intValue());
            } finally {
                release.release();
            }
            assertEquals(42, first.get(3, TimeUnit.SECONDS).intValue());
            assertEquals(42, state.prepare(() -> -1, () -> -2));
        }
    }

    @Test @Timeout(10)
    void consumedAndRejectedPreparationBuffersAreReleased() throws Exception {
        var received = new CountDownLatch(1);
        var accepted = new ChannelPreparation.Sequence(1234);
        var rejected = new ChannelPreparation.Sequence(1235);
        var ingress = new ChannelIngress(new ChannelInboundHandlerAdapter() {
            @Override public void channelRead(ChannelHandlerContext ctx, Object message) {
                assertSame(accepted, message);
                assertEquals(1234, accepted.readInt());
                received.countDown();
            }
        });
        var channel = new EmbeddedChannel(ingress);
        try {
            channel.pipeline().fireChannelRead(accepted);
            assertTrue(received.await(3, TimeUnit.SECONDS));
            ingress.stopAccepting();
            channel.pipeline().fireChannelRead(rejected);
            assertEquals(0, rejected.refCnt());
        } finally {
            channel.finishAndReleaseAll();
            ingress.awaitStopped(3000);
        }
        assertEquals(0, accepted.refCnt());
        assertEquals(1, ingress.stats().processed());
        assertEquals(1, ingress.stats().rejected());
    }

    @Test @Timeout(30)
    void eachHandoffOwnsItsTransportAndFullyStopsAfterTheLastSequence() {
        for (int attempt = 0; attempt < 2; attempt++) {
            var result = ChannelPreparation.handoff();
            assertEquals(8 * ChannelOutbox.SLICE, result.frames());
            var input = result.ingress();
            assertEquals(384, input.accepted());
            assertTrue(input.accepted() <= ChannelIngress.PacketRate.BURST);
            assertEquals(input.accepted(), input.processed());
            assertEquals(0, input.queued());
            assertEquals(0, input.bytes());
            assertEquals(0, input.rejected());
            assertEquals(0, input.pauses());
            assertTrue(input.maxWaitNanos() > 0);
            assertFalse(input.overloaded());
            assertTrue(input.stopped());
        }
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
