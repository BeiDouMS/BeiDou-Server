package org.gms.client;

import org.gms.net.netty.ChannelIngress;
import org.gms.util.BCrypt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Timeout(20)
class LoginVerificationTest {
    @Test void configuredBudgetReservesChannelCapacityAndCannotOversubscribe() {
        assertEquals(1, LoginVerification.threads(1, 16));
        assertEquals(1, LoginVerification.threads(2, 5));
        assertEquals(9, LoginVerification.threads(10, 0));
        assertEquals(10, LoginVerification.threads(12, 0));
        assertEquals(14, LoginVerification.threads(16, -1));
        assertEquals(15, LoginVerification.threads(16, 200));
        assertEquals(16, LoginVerification.threads(18, 0));
        assertEquals(16, LoginVerification.threads(128, Integer.MAX_VALUE));
        assertEquals(6, LoginVerification.threads(24, 6));
    }

    @Test void boundedCpuAndRealVerification() {
        assertEquals(1, LoginVerification.threads(1));
        assertEquals(9, LoginVerification.threads(10));
        assertEquals(16, LoginVerification.threads(128));
        String hash = BCrypt.hashpw("fixture", BCrypt.gensalt(5));
        assertEquals(LoginVerification.Result.MATCH, LoginVerification.verify("fixture", hash));
        assertEquals(LoginVerification.Result.MISMATCH, LoginVerification.verify("other", hash));
    }

    @Test void recordsStartedWorkWithoutRecordingInputOrCountingRejectedTasks() {
        var before = LoginVerification.stats();
        var hash = BCrypt.hashpw("test", BCrypt.gensalt(4));
        assertEquals(LoginVerification.Result.MATCH, LoginVerification.verify("test", hash));
        var after = LoginVerification.stats();
        assertEquals(before.started() + 1, after.started());
        assertEquals(before.guarded(), after.guarded());
        assertTrue(after.waitNanos() > before.waitNanos());
        assertTrue(after.maxWaitNanos() >= after.waitNanos() - before.waitNanos());
        assertTrue(after.largestPool() > 0 && after.largestPool() <= LoginVerification.parallelism());
        assertEquals(0, after.queued());
        assertEquals(0, after.running());
        assertEquals(before.completed() + 1, after.completed());
        assertTrue(after.workNanos() > before.workNanos());
        assertTrue(after.peakRunning() > 0 && after.peakRunning() <= after.largestPool());
        assertTrue(after.cpuSamples() == before.cpuSamples() || after.cpuSamples() == before.cpuSamples() + 1);
        assertTrue(after.cpuNanos() >= before.cpuNanos());
    }

    @Test void deadlineReachedBeforeStartingWorkSkipsEvenAnOtherwiseValidRequest() throws Exception {
        var executor = mock(ThreadPoolExecutor.class);
        var result = new AtomicReference<FutureTask<?>>();
        doAnswer(invocation -> {
            FutureTask<?> task = invocation.getArgument(0);
            result.set(task);
            Thread.sleep(20);
            task.run();
            return null;
        }).when(executor).execute(any());
        String stored = BCrypt.hashpw("test", BCrypt.gensalt(4));
        assertEquals(LoginVerification.Result.BUSY,
                LoginVerification.verify(executor, "test", stored, 1, TimeUnit.MILLISECONDS));
        assertNotNull(result.get());
        assertNull(result.get().get());
    }

    @Test void timeoutOrOverloadCannotAuthenticateOrRunOnTheCaller() throws Exception {
        var stop = new CountDownLatch(1);
        var start = new CountDownLatch(1);
        try (var pool = LoginVerification.create(1, 1)) {
            try {
                pool.submit(() -> { start.countDown(); stop.await(); return null; });
                assertTrue(start.await(3, TimeUnit.SECONDS));
                assertEquals(LoginVerification.Result.BUSY,
                        LoginVerification.verify(pool, "test", "", 2, TimeUnit.MILLISECONDS));
                assertTrue(pool.getQueue().isEmpty());
                pool.submit(() -> {});
                assertEquals(LoginVerification.Result.BUSY,
                        LoginVerification.verify(pool, "test", "", 2, TimeUnit.MILLISECONDS));
                assertEquals(1, pool.getQueue().size());
            } finally {
                stop.countDown();
            }
        }
    }

    @Test void disconnectedWaiterIsRemovedAndCannotConsumeAResult() throws Exception {
        var input = mock(ChannelIngress.class);
        when(input.beginLoginVerification(any())).thenReturn(true);
        var release = new CountDownLatch(1);
        var started = new CountDownLatch(1);
        try (var pool = LoginVerification.create(1, 1); var caller = Executors.newVirtualThreadPerTaskExecutor()) {
            try {
                pool.submit(() -> { started.countDown(); release.await(); return null; });
                assertTrue(started.await(3, TimeUnit.SECONDS));
                var result = caller.submit(() -> LoginVerification.verify(pool, input, "fixture", "",
                        TimeUnit.SECONDS.toNanos(8)));
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
                while (pool.getQueue().isEmpty() && System.nanoTime() < deadline) Thread.sleep(5);
                var pending = assertInstanceOf(FutureTask.class, pool.getQueue().peek());
                assertTrue(pending.cancel(false));
                assertEquals(LoginVerification.Result.BUSY, result.get(3, TimeUnit.SECONDS));
                assertTrue(pool.getQueue().isEmpty());
                verify(input).finishLoginVerification(any());
            } finally {
                release.countDown();
            }
        }
    }

    @Test void sessionLossAfterVerificationRejectsEvenACorrectPassword() {
        var input = mock(ChannelIngress.class);
        when(input.beginLoginVerification(any())).thenReturn(true);
        when(input.finishLoginVerification(any())).thenReturn(false);
        String encoded = BCrypt.hashpw("fixture", BCrypt.gensalt(5));
        assertEquals(LoginVerification.Result.BUSY, LoginVerification.verify(input, "fixture", encoded));
        verify(input).finishLoginVerification(any());
    }

    @Test void disconnectAfterOfferFreesTheOnlySlotBeforeExecuteReturns() throws Exception {
        var input = mock(ChannelIngress.class);
        when(input.beginLoginVerification(any())).thenReturn(true);
        var enqueued = new CountDownLatch(1);
        var finishSubmit = new CountDownLatch(1);
        var releaseWorker = new CountDownLatch(1);
        try (var pool = LoginVerification.create(1, 1); var caller = Executors.newVirtualThreadPerTaskExecutor()) {
            try {
                pool.submit(() -> { releaseWorker.await(); return null; });
                var blocked = mock(ThreadPoolExecutor.class);
                when(blocked.getQueue()).thenReturn(pool.getQueue());
                doAnswer(call -> {
                    pool.execute(call.getArgument(0));
                    enqueued.countDown();
                    assertTrue(finishSubmit.await(8, TimeUnit.SECONDS));
                    return null;
                }).when(blocked).execute(any());
                var result = caller.submit(() -> LoginVerification.verify(blocked, input, "fixture", "",
                        TimeUnit.SECONDS.toNanos(10)));
                assertTrue(enqueued.await(3, TimeUnit.SECONDS));
                var pending = assertInstanceOf(FutureTask.class, pool.getQueue().peek());
                assertTrue(pending.cancel(false));
                assertFalse(result.isDone());
                var replacement = pool.submit(() -> 42);
                assertSame(replacement, pool.getQueue().peek());
                assertFalse(replacement.isDone());
                finishSubmit.countDown();
                assertEquals(LoginVerification.Result.BUSY, result.get(3, TimeUnit.SECONDS));
                verify(input).finishLoginVerification(any());
                releaseWorker.countDown();
                assertEquals(42, replacement.get(3, TimeUnit.SECONDS));
            } finally {
                finishSubmit.countDown();
                releaseWorker.countDown();
            }
        }
    }

    @Test void cancelledBacklogFreesCapacityWithoutReorderingOrRunningWorkOnSubmitter() throws Exception {
        var input = mock(ChannelIngress.class);
        when(input.beginLoginVerification(any())).thenReturn(true);
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var order = new ArrayList<Integer>();
        try (var pool = LoginVerification.create(1, 32); var caller = Executors.newVirtualThreadPerTaskExecutor()) {
            try {
                pool.submit(() -> { started.countDown(); release.await(); return null; });
                assertTrue(started.await(3, TimeUnit.SECONDS));
                var result = caller.submit(() -> LoginVerification.verify(pool, input, "fixture", "",
                        TimeUnit.SECONDS.toNanos(10)));
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
                while (pool.getQueue().isEmpty() && System.nanoTime() < deadline) Thread.sleep(5);
                var pending = assertInstanceOf(FutureTask.class, pool.getQueue().peek());
                var alsoCancelled = pool.submit(() -> order.add(-3));
                for (int n = 0; n < 30; n++) {
                    int id = n;
                    pool.execute(() -> order.add(id));
                }
                assertThrows(RejectedExecutionException.class, () -> pool.execute(() -> order.add(-1)));
                assertTrue(alsoCancelled.cancel(false));
                assertTrue(pending.cancel(false));
                assertEquals(LoginVerification.Result.BUSY, result.get(3, TimeUnit.SECONDS));
                var go = new CountDownLatch(1);
                var a = caller.submit(() -> { go.await(); return pool.submit(() -> order.add(30)); });
                var b = caller.submit(() -> { go.await(); return pool.submit(() -> order.add(31)); });
                go.countDown();
                var first = a.get(3, TimeUnit.SECONDS);
                var second = b.get(3, TimeUnit.SECONDS);
                assertEquals(32, pool.getQueue().size());
                assertFalse(pool.getQueue().contains(pending));
                assertFalse(pool.getQueue().contains(alsoCancelled));
                assertTrue(order.isEmpty());
                assertThrows(RejectedExecutionException.class, () -> pool.execute(() -> order.add(-2)));
                release.countDown();
                first.get(3, TimeUnit.SECONDS);
                second.get(3, TimeUnit.SECONDS);
                assertEquals(32, order.size());
                for (int i = 0; i < 30; i++) assertEquals(i, order.get(i));
                assertTrue(order.contains(30) && order.contains(31));
                assertTrue(pool.getQueue().isEmpty());
                verify(input).finishLoginVerification(pending);
            } finally {
                release.countDown();
            }
        }
    }

    @Test void interruptedOrUnownedLoginIsCountedOnceAndNeverRuns() {
        var input = mock(ChannelIngress.class);
        var before = LoginVerification.outcomes();
        long work = LoginVerification.stats().started();
        assertEquals(LoginVerification.Result.BUSY, LoginVerification.verify(input, "fixture", ""));
        verify(input, never()).finishLoginVerification(any());
        try {
            Thread.currentThread().interrupt();
            assertEquals(LoginVerification.Result.BUSY, LoginVerification.verify("fixture", ""));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
        var after = LoginVerification.outcomes();
        assertEquals(before.cancelled() + 2, after.cancelled());
        assertEquals(before.rejected(), after.rejected());
        assertEquals(before.timedOut(), after.timedOut());
        assertEquals(before.failed(), after.failed());
        assertEquals(work, LoginVerification.stats().started());
    }
}
