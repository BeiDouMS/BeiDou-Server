package org.gms.server.maps;

import io.netty.buffer.Unpooled;
import org.gms.net.packet.ByteBufInPacket;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;


import static org.junit.jupiter.api.Assertions.*;

/** 仅使用两字节序号模拟消息的所有权，无账户、套接字或数据库。 */
@Timeout(30)
class ScratchLoginQueueTest {
    @Test void dispatchRunsInlineOnTheIngressThreadAndTracksCompletion() throws Exception {
        var queue = new ScratchLoginQueue();
        var thread = Thread.currentThread();
        var input = Unpooled.buffer(4).writeZero(4);
        try {
            queue.dispatch(new ByteBufInPacket(input), packet -> {
                assertSame(thread, Thread.currentThread());
                assertEquals(4, packet.available());
                assertEquals(1, queue.stats().inFlight());
            });
            assertEquals(0, queue.stats().inFlight());
            assertEquals(1, queue.stats().approved());
            assertEquals(1, queue.stats().peakInFlight());
        } finally {
            input.release();
        }
    }

    @Test void failedDispatchIsNotApprovedOrLeftOutstanding() {
        var queue = new ScratchLoginQueue();
        var input = Unpooled.buffer(2).writeZero(2);
        try {
            assertThrows(IllegalStateException.class, () -> queue.dispatch(new ByteBufInPacket(input),
                    packet -> { throw new IllegalStateException(); }));
            assertEquals(1, queue.stats().requests());
            assertEquals(0, queue.stats().approved());
            assertEquals(0, queue.stats().inFlight());
        } finally {
            input.release();
        }
    }

    @Test void interruptedCloseDrainsAdmittedRequestsAndRejectsNewWork() throws Exception {
        var queue = new ScratchLoginQueue();
        var active = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        var input = Unpooled.buffer(2).writeZero(2);
        try (var workers = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var task = workers.submit(() -> {
                queue.dispatch(new ByteBufInPacket(input), request -> {
                    active.countDown();
                    release.await();
                });
                return null;
            });
            try {
                assertTrue(active.await(3, java.util.concurrent.TimeUnit.SECONDS));
                queue.stopAccepting();
                assertThrows(java.util.concurrent.RejectedExecutionException.class,
                        () -> queue.dispatch(new ByteBufInPacket(input), packet -> fail()));
                var closed = workers.submit(() -> {
                    Thread.currentThread().interrupt();
                    queue.close();
                    return Thread.interrupted();
                });
                assertThrows(java.util.concurrent.TimeoutException.class,
                        () -> closed.get(100, java.util.concurrent.TimeUnit.MILLISECONDS));
                release.countDown();
                task.get();
                assertTrue(closed.get());
                assertEquals(0, queue.stats().inFlight());
            } finally {
                release.countDown();
            }
        } finally {
            input.release();
        }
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
