package org.gms.server.maps;

import io.netty.buffer.Unpooled;
import org.gms.net.packet.ByteBufInPacket;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** 仅使用两字节序号模拟消息的所有权，无账户、套接字或数据库。 */
@Timeout(30)
class ScratchLoginQueueTest {
    private static void enqueue(ScratchLoginQueue queue, int marker, ScratchLoginQueue.Handler handler,
                                AtomicReference<Throwable> failed) {
        var input = Unpooled.buffer(2, 2).writeShortLE(marker);
        try {
            queue.submit(new ByteBufInPacket(input), handler, e -> failed.compareAndSet(null, e));
        } finally {
            assertTrue(input.release());
        }
    }

    @Test void countsQueuedAndRunningRequestsSeparatelyAndOwnsPayloadAfterIngressReturns() throws Exception {
        var queue = new ScratchLoginQueue(8, 2, Thread.ofPlatform().daemon().factory());
        var both = new CountDownLatch(2);
        var release = new CountDownLatch(1);
        var done = new CountDownLatch(8);
        var failed = new AtomicReference<Throwable>();
        try (queue) {
            try {
                for (int id = 1; id <= 8; id++) {
                    int marker = id;
                    enqueue(queue, marker, packet -> {
                        both.countDown();
                        assertTrue(release.await(10, TimeUnit.SECONDS));
                        assertEquals(marker, packet.readShort());
                        assertEquals(0, packet.available());
                        done.countDown();
                    }, failed);
                }
                assertTrue(both.await(5, TimeUnit.SECONDS));
                var peak = queue.stats();
                assertEquals(8, peak.requests());
                assertEquals(8, peak.peakInFlight());
                assertEquals(2, peak.peakWorkers());
                assertEquals(0, peak.approved());
            } finally {
                release.countDown();
            }
            assertTrue(done.await(5, TimeUnit.SECONDS));
        }
        assertNull(failed.get());
        assertEquals(0, queue.stats().inFlight());
        assertEquals(8, queue.stats().approved());
    }

    @Test void stoppingAllowsInFlightWorkToFinishAndDiscardsTheWaitingRequest() throws Exception {
        var queue = new ScratchLoginQueue(2, 1, Thread.ofPlatform().daemon().factory());
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var applied = new AtomicInteger();
        var failed = new AtomicReference<Throwable>();
        try (queue) {
            try {
                enqueue(queue, 1, packet -> {
                    started.countDown();
                    assertTrue(release.await(10, TimeUnit.SECONDS));
                    applied.incrementAndGet();
                }, failed);
                assertTrue(started.await(5, TimeUnit.SECONDS));
                enqueue(queue, 2, packet -> applied.incrementAndGet(), failed);
                queue.stopAccepting();
                assertThrows(RejectedExecutionException.class,
                        () -> enqueue(queue, 3, packet -> applied.incrementAndGet(), failed));
                assertEquals(2, queue.stats().inFlight());
            } finally {
                release.countDown();
            }
        }
        assertNull(failed.get());
        assertEquals(1, applied.get());
        assertEquals(1, queue.stats().approved());
        assertEquals(0, queue.stats().inFlight());
    }

    @Test void oversizedFramesDoNotEnterQueueAndFailedHandlerErasesPrivateCopy() {
        var oversized = Unpooled.buffer(257, 257).writeZero(257);
        try {
            assertThrows(IllegalArgumentException.class,
                    () -> ScratchLoginQueue.copy(new ByteBufInPacket(oversized)));
            assertEquals(0, oversized.readerIndex());
        } finally {
            oversized.release();
        }
        var copy = new byte[]{1, 2};
        assertThrows(IllegalStateException.class, () -> ScratchLoginQueue.process(copy, packet -> {
            throw new IllegalStateException();
        }));
        assertArrayEquals(new byte[2], copy);
    }
}
