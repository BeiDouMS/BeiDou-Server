package org.gms.client;

import org.gms.net.netty.ChannelIngress;
import org.gms.util.BCrypt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Timeout(20)
class LoginVerificationTest {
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
}
