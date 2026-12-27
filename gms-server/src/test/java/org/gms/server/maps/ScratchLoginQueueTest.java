package org.gms.server.maps;

import io.netty.buffer.Unpooled;
import org.gms.net.packet.ByteBufInPacket;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.*;

/** 仅使用模拟消息和同步闩锁，无账户、套接字或数据库。 */
@Timeout(30)
class ScratchLoginQueueTest {
    @Test void saturatedFieldEntriesDoNotHoldUpSelectionOrExpandTheQueue() throws Exception {
        var threads = Thread.ofPlatform().daemon().factory();
        var started = new CountDownLatch(ScratchLoginPeer.REQUEST_LIMIT);
        var release = new CountDownLatch(1);
        var jobs = new ArrayList<Future<Void>>();
        try (var entries = ScratchLogin.TransitionWorkers.entries(threads);
             var selections = ScratchLogin.TransitionWorkers.selections(threads)) {
            try {
                for (int i = 0; i < ScratchLoginPeer.REQUEST_LIMIT; i++) {
                    jobs.add(entries.submit(() -> {
                        started.countDown();
                        release.await();
                    }));
                }
                assertTrue(started.await(5, TimeUnit.SECONDS));
                for (int i = 0; i < 24; i++) jobs.add(entries.submit(() -> {}));
                assertThrows(RejectedExecutionException.class, () -> entries.submit(() -> fail()));
                selections.submit(() -> assertEquals(1, release.getCount())).get(5, TimeUnit.SECONDS);
                selections.verify("select", 1);
            } finally {
                release.countDown();
            }
            for (var job : jobs) job.get(5, TimeUnit.SECONDS);
            entries.verify("entry", jobs.size());
        }
    }

    @Test void failedEntryDoesNotCountAsCompleteAndCloseDrainsAfterIngressReleasesFrame() throws Exception {
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var buffer = Unpooled.buffer(4).writeIntLE(42);
        byte[] copy;
        try {
            copy = ScratchLoginQueue.copy(new ByteBufInPacket(buffer));
        } finally {
            buffer.release();
        }
        try (var entries = ScratchLogin.TransitionWorkers.entries(Thread.ofPlatform().daemon().factory());
             var closer = Executors.newVirtualThreadPerTaskExecutor()) {
            var failed = entries.submit(() -> { throw new IllegalStateException(); });
            assertInstanceOf(IllegalStateException.class, assertThrows(ExecutionException.class, failed::get).getCause());
            var job = entries.submit(() -> ScratchLoginQueue.process(copy, packet -> {
                started.countDown();
                release.await();
                assertEquals(42, packet.readInt());
                assertEquals(0, packet.available());
            }));
            try {
                assertTrue(started.await(5, TimeUnit.SECONDS));
                entries.stopAccepting();
                assertThrows(RejectedExecutionException.class, () -> entries.submit(() -> fail()));
                var closing = closer.submit(() -> {
                    Thread.currentThread().interrupt();
                    entries.close();
                    return Thread.interrupted();
                });
                assertThrows(TimeoutException.class, () -> closing.get(100, TimeUnit.MILLISECONDS));
                release.countDown();
                job.get(5, TimeUnit.SECONDS);
                assertTrue(closing.get(5, TimeUnit.SECONDS));
                entries.verify("entry", 1);
                assertArrayEquals(new byte[4], copy);
            } finally {
                release.countDown();
            }
        }
    }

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
