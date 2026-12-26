package org.gms.client;

import org.gms.net.netty.ChannelIngress;
import org.gms.util.BCrypt;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.TimeoutException;

/** CPU 密集的密码校验与频道调度分离。只在读库连接归还后调用，不缓存口令或校验结果。 */
public final class LoginVerification {
    private static final int THREADS = threads(Runtime.getRuntime().availableProcessors());
    private static final ThreadPoolExecutor WORKERS = create(THREADS, 1536);

    private static final AtomicLong started = new AtomicLong();
    private static final AtomicLong guarded = new AtomicLong();
    private static final AtomicLong maxWait = new AtomicLong();
    private static final AtomicLong waitTotal = new AtomicLong();
    private static final AtomicInteger peakQueued = new AtomicInteger();

    /** 进程内累计。只统计开始执行的任务，取消后未运行的任务不进入等待时间样本。 */
    public record Stats(long started, long guarded, long waitNanos, long maxWaitNanos,
                        int peakQueued, int largestPool, int queued) {}

    public static Stats stats() {
        return new Stats(started.get(), guarded.get(), waitTotal.get(), maxWait.get(),
                peakQueued.get(), WORKERS.getLargestPoolSize(), WORKERS.getQueue().size());
    }

    private LoginVerification() {}

    static int threads(int processors) {
        return Math.clamp(processors - 1L, 1, 16);
    }

    public static int parallelism() {
        return THREADS;
    }

    static ThreadPoolExecutor create(int threads, int queued) {
        var executor = new ThreadPoolExecutor(threads, threads, 30, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(queued), Thread.ofPlatform().daemon()
                .inheritInheritableThreadLocals(false).name("083-login-verify-", 0).factory());
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    enum Result { MATCH, MISMATCH, BUSY }

    static Result verify(String password, String encoded) {
        return verify(null, password, encoded);
    }

    static Result verify(ChannelIngress input, String password, String encoded) {
        return verify(WORKERS, input, password, encoded, ChannelIngress.LOGIN_VERIFICATION_NANOS);
    }

    static Result verify(ThreadPoolExecutor pool, String password, String encoded, long timeout, TimeUnit unit) {
        return verify(pool, null, password, encoded, unit.toNanos(timeout));
    }

    static Result verify(ThreadPoolExecutor pool, ChannelIngress input, String password, String encoded, long budget) {
        if (budget <= 0 || Thread.currentThread().isInterrupted()) return Result.BUSY;
        long start = System.nanoTime();
        var task = new FutureTask<>(() -> {
            if (pool == WORKERS) {
                long elapsed = System.nanoTime() - start;
                waitTotal.addAndGet(elapsed);
                maxWait.accumulateAndGet(elapsed, Math::max);
                if (input != null) guarded.incrementAndGet();
                started.incrementAndGet();
            }
            return BCrypt.checkpw(password, encoded);
        });
        if (input != null && !input.beginLoginVerification(task)) return Result.BUSY;

        Result outcome;
        boolean active;
        try {
            if (task.isCancelled()) return Result.BUSY;
            pool.execute(task);
            if (pool == WORKERS) peakQueued.accumulateAndGet(pool.getQueue().size(), Math::max);
            long remaining = budget - (System.nanoTime() - start);
            if (remaining <= 0) return Result.BUSY;
            boolean match = task.get(remaining, TimeUnit.NANOSECONDS);
            if (System.nanoTime() - start >= budget || Thread.currentThread().isInterrupted()) return Result.BUSY;
            outcome = match ? Result.MATCH : Result.MISMATCH;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Result.BUSY;
        } catch (RejectedExecutionException | CancellationException | TimeoutException | ExecutionException unavailable) {
            return Result.BUSY;
        } finally {
            // 过期与断线均撤销排队；在途纯校验不持有连接，迟到的结果不会再用于登录。
            if (!task.isDone()) task.cancel(false);
            if (task.isCancelled()) pool.remove(task);
            active = input == null || input.finishLoginVerification(task);
        }
        return active ? outcome : Result.BUSY;
    }
}
