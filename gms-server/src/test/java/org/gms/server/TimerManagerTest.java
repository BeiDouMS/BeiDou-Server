package org.gms.server;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicInteger;

import static java.util.concurrent.TimeUnit.DAYS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(30)
class TimerManagerTest {
    private static final long LATER = DAYS.toMillis(1);
    private final TimerManager manager = new TimerManager(1, 1);

    @AfterEach
    void tearDown() {
        manager.stop();
    }

    @Test
    void lifecycleCancelsBothQueuesAndCanRestart() throws Exception {
        assertTrue(manager.isShutdown());
        assertTrue(manager.isTerminated());
        assertEquals(0, manager.getQueuedTasks());
        assertEquals(0, manager.getActiveCount());
        assertEquals(0, manager.getTaskCount());
        assertEquals(0, manager.getCompletedTaskCount());
        assertThrows(RejectedExecutionException.class, () -> manager.schedule(() -> {}, 0));
        manager.stop();
        manager.start();
        ScheduledFuture<?> once = manager.schedule(() -> {}, LATER);
        ScheduledFuture<?> fixed = manager.register(() -> {}, LATER, LATER);
        ScheduledFuture<?> save = manager.registerWithFixedDelay(() -> {}, LATER, LATER);
        manager.start();
        assertFalse(manager.isShutdown());
        assertEquals(3, manager.getQueuedTasks());
        manager.stop();
        manager.stop();
        assertTrue(once.isCancelled());
        assertTrue(fixed.isCancelled());
        assertTrue(save.isCancelled());
        assertTrue(manager.isShutdown());
        assertEquals(0, manager.getQueuedTasks());
        assertThrows(RejectedExecutionException.class, () -> manager.registerWithFixedDelay(() -> {}, LATER, 0));
        manager.start();
        AtomicInteger calls = new AtomicInteger();
        manager.scheduleAtTimestamp(calls::incrementAndGet, System.currentTimeMillis() - 1).get(5, SECONDS);
        assertEquals(1, calls.get());
    }

    @Test
    void blockedSaveDoesNotStarveTimersOrRunOverlappingSave() throws Exception {
        manager.start();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch nextSave = new CountDownLatch(1);
        try {
            var first = manager.registerWithFixedDelay(() -> {
                entered.countDown();
                try {
                    release.await(15, SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }, LATER, 0);
            assertTrue(entered.await(5, SECONDS));
            var second = manager.registerWithFixedDelay(nextSave::countDown, LATER, 0);
            CountDownLatch tick = new CountDownLatch(1);
            var old = manager.register(() -> {}, LATER, LATER);
            var updated = manager.update(old, tick::countDown, LATER);
            assertTrue(old.isCancelled());
            assertTrue(tick.await(5, SECONDS));
            assertEquals(1, nextSave.getCount());
            assertTrue(manager.getActiveCount() >= 1);
            release.countDown();
            assertTrue(nextSave.await(5, SECONDS));
            manager.stop(first);
            manager.stop(second);
            manager.stop(updated);
        } finally {
            release.countDown();
        }
    }

    @Test
    void simultaneousStartsShareOneQueueAndCancellationsAreRemovedImmediately() throws Exception {
        int writers = 8;
        int tasksEach = 256;
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(writers)) {
            List<Future<List<ScheduledFuture<?>>>> results = new ArrayList<>();
            for (int i = 0; i < writers; i++) {
                results.add(executor.submit(() -> {
                    start.await();
                    manager.start();
                    List<ScheduledFuture<?>> futures = new ArrayList<>();
                    for (int j = 0; j < tasksEach; j++) {
                        futures.add(manager.schedule(() -> {}, LATER));
                    }
                    return futures;
                }));
            }
            start.countDown();
            List<ScheduledFuture<?>> all = new ArrayList<>();
            for (var result : results) {
                all.addAll(result.get(10, SECONDS));
            }
            assertEquals(writers * tasksEach, manager.getQueuedTasks());
            all.forEach(manager::stop);
            assertEquals(0, manager.getQueuedTasks());
        }
    }

    @Test
    void timerCanRestartServerAndScheduleAgainWithoutInterruptingItself() throws Exception {
        manager.start();
        ScheduledFuture<?> stale = manager.schedule(() -> {}, LATER);
        CompletableFuture<Boolean> result = new CompletableFuture<>();
        CompletableFuture<ScheduledFuture<?>> due = new CompletableFuture<>();
        manager.schedule(() -> {
            due.complete(manager.schedule(() -> {}, 0));
            manager.stop();
            boolean interrupted = Thread.currentThread().isInterrupted();
            manager.start();
            manager.schedule(() -> result.complete(interrupted), 0);
        }, 0).get(5, SECONDS);
        assertFalse(result.get(5, SECONDS));
        assertTrue(stale.isCancelled());
        assertTrue(due.get(5, SECONDS).isCancelled());
    }

    @Test
    void previousWorkerCannotResubmitToNewGeneration() throws Exception {
        manager.start();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch restarted = new CountDownLatch(1);
        CompletableFuture<Boolean> rejected = new CompletableFuture<>();
        manager.schedule(() -> {
            entered.countDown();
            try {
                while (restarted.getCount() != 0) {
                    try {
                        if (!restarted.await(10, SECONDS)) {
                            rejected.complete(false);
                            return;
                        }
                    } catch (InterruptedException ignored) {
                        // 模拟旧任务在 IO 结束后仍尝试投递下一轮。
                    }
                }
                manager.schedule(() -> {}, LATER);
                rejected.complete(false);
            } catch (RejectedExecutionException expected) {
                rejected.complete(true);
            }
        }, 0);
        try {
            assertTrue(entered.await(5, SECONDS));
            manager.stop();
            manager.start();
        } finally {
            restarted.countDown();
        }
        assertTrue(rejected.get(5, SECONDS));
        assertEquals(0, manager.getQueuedTasks());
    }
}
