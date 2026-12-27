package org.gms.client;

import org.gms.net.netty.ChannelIngress;
import org.gms.util.BCrypt;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

/** CPU 密集的密码校验与频道调度分离。只在读库连接归还后调用，不缓存口令或校验结果。 */
public final class LoginVerification {
    // 可显式选择原进程内模式用于回滚。运行中服务失效绝不在游戏线程回退执行。
    private static final boolean ISOLATED = !Boolean.getBoolean("maple.loginInProcess");
    private static final LoginCpuPlan CPU_PLAN = LoginCpuPlan.configured();
    private static final int PROCESSORS = Runtime.getRuntime().availableProcessors();
    private static final int THREADS = budget(ISOLATED, PROCESSORS,
            CPU_PLAN.requestedWorkers(Integer.getInteger("maple.loginWorkerCpus", 0)),
            Integer.getInteger("maple.loginVerificationThreads", 0));
    private static final LoginWorkerProcess SERVICE = ISOLATED ? new LoginWorkerProcess(THREADS, CPU_PLAN) : null;

    static {
        CPU_PLAN.install(ISOLATED);
        if (SERVICE != null) Runtime.getRuntime().addShutdownHook(
                Thread.ofPlatform().name("083-auth-stop").unstarted(SERVICE::close));
    }

    /** 显式划分 CPU 时在开放监听前检查子进程就绪，不让首批登录承担进程启动。 */
    public static void prepareIsolated() {
        if (CPU_PLAN.worker() == 0) return;
        try {
            SERVICE.prepare();
            // 只预启动平台线程。仍允许空闲超时，不提前占用校验名额。
            WORKERS.prestartAllCoreThreads();
        } catch (Exception failure) {
            SERVICE.close();
            if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new IllegalStateException(failure);
        }
    }

    static int budget(boolean isolated, int processors, int dedicated, int requested) {
        if (!isolated) return threads(processors, requested);
        int normal = processors > 20 ? processors - 4 : threads(processors);
        // 独立 JVM 可由部署方分配单独的计算预算。旧的显式上限仍然有效。
        int slots = Math.clamp(dedicated > 0 ? dedicated : normal, 1, LoginWorker.MAX_WORKERS);
        return requested > 0 ? Math.min(slots, requested) : slots;
    }

    public record ServiceStats(long pid, long starts, long replies) {}

    public static ServiceStats serviceStats() {
        return SERVICE == null ? new ServiceStats(-1, 0, 0)
                : new ServiceStats(SERVICE.pid(), SERVICE.starts(), SERVICE.replies());
    }

    private static final ThreadPoolExecutor WORKERS = create(THREADS, 1536);

    private static final ThreadMXBean CPU = ManagementFactory.getThreadMXBean();
    private static final AtomicInteger running = new AtomicInteger();
    private static final AtomicInteger peakRunning = new AtomicInteger();
    private static final AtomicLong completed = new AtomicLong();
    private static final AtomicLong workNanos = new AtomicLong();
    private static final AtomicLong cpuNanos = new AtomicLong();
    private static final AtomicLong cpuSamples = new AtomicLong();
    private static final AtomicLong started = new AtomicLong();
    private static final AtomicLong guarded = new AtomicLong();
    private static final AtomicLong maxWait = new AtomicLong();
    private static final AtomicLong waitTotal = new AtomicLong();
    private static final AtomicInteger peakQueued = new AtomicInteger();
    private static final AtomicLong timedOut = new AtomicLong();
    private static final AtomicLong rejected = new AtomicLong();
    private static final AtomicLong cancelled = new AtomicLong();
    private static final AtomicLong failed = new AtomicLong();

    /** 仅统计生产池返回 BUSY 的原因。正常的口令不匹配不计入。 */
    public record Outcomes(long timedOut, long rejected, long cancelled, long failed) {}

    public static Outcomes outcomes() {
        return new Outcomes(timedOut.get(), rejected.get(), cancelled.get(), failed.get());
    }

    /** 进程内累计。只统计开始执行的任务，取消后未运行的任务不进入等待时间样本。 */
    public record Stats(long started, long guarded, long waitNanos, long maxWaitNanos,
                        int peakQueued, int largestPool, int queued, int running, int peakRunning,
                        long completed, long workNanos, long cpuNanos, long cpuSamples) {}

    public static Stats stats() {
        return new Stats(started.get(), guarded.get(), waitTotal.get(), maxWait.get(),
                peakQueued.get(), WORKERS.getLargestPoolSize(), WORKERS.getQueue().size(),
                running.get(), peakRunning.get(), completed.get(), workNanos.get(), cpuNanos.get(), cpuSamples.get());
    }

    private LoginVerification() {}

    static int threads(int processors) {
        return threads(processors, 0);
    }

    static int threads(int processors, int requested) {
        // 只按 JVM 可见预算计算。给频道及交接预留余量，显式配置也不超过 16 或挤占最后一核。
        int limit = Math.clamp(processors - 1L, 1, 16);
        if (requested > 0) return Math.min(requested, limit);
        return processors >= 12 ? Math.min(processors - 2, limit) : limit;
    }

    public static long lendFailures() {
        return SERVICE == null ? 0 : SERVICE.lendFailures();
    }

    public static boolean idleCoresLent() {
        return SERVICE != null && SERVICE.idleCoresLent();
    }

    public static int parallelism() {
        return THREADS;
    }

    static ThreadPoolExecutor create(int threads, int queued) {
        var executor = new ThreadPoolExecutor(threads, threads, 30, TimeUnit.SECONDS,
                new PendingQueue(queued), Thread.ofPlatform().daemon()
                .inheritInheritableThreadLocals(false).name("083-login-verify-", 0).factory()) {
            @Override protected void afterExecute(Runnable job, Throwable error) {
                // 取消和排队逾期的任务可能不进入校验体。在平台工作线程统一检查最后一项。
                if (this == WORKERS && CPU_PLAN.lend() != 0 && running.get() == 0 && getQueue().isEmpty()) {
                    SERVICE.lendIfIdle();
                }
            }
        };
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    // 取消可能来自 Netty 线程。只发信号，不在该线程遍历队列或等待队列锁。
    // 大队列中的已取消 FutureTask 已清空其 Callable，出队时不会执行校验。
    // 有新请求且队列确实已满时，才由提交者一次性回收这些空位，保留有效请求顺序。
    private static final class PendingQueue extends ArrayBlockingQueue<Runnable> {
        private final AtomicBoolean dirty = new AtomicBoolean();
        private final ReentrantLock overflow = new ReentrantLock();

        PendingQueue(int capacity) {
            super(capacity);
        }

        @Override public boolean offer(Runnable job) {
            if (super.offer(job)) return true;
            // 只串行处理溢出。另一个提交者可能正在回收多个空位，先重试再判断是否仍满。
            overflow.lock();
            try {
                if (super.offer(job)) return true;
                if (!dirty.compareAndSet(true, false)) return false;
                removeIf(entry -> entry instanceof FutureTask<?> task && task.isCancelled());
                return super.offer(job);
            } finally {
                overflow.unlock();
            }
        }
    }

    private static final class Verification extends FutureTask<Boolean> {
        private volatile PendingQueue queue;
        private boolean submitted;

        Verification(ThreadPoolExecutor pool, Callable<Boolean> check) {
            super(check);
            queue = pool.getQueue() instanceof PendingQueue pending ? pending : null;
        }

        void submitted() {
            submitted = true;
            // 若取消早于入队，首次信号可能已被上一轮清理消耗，发布后再检查一次。
            signalCancellation();
        }

        private void signalCancellation() {
            PendingQueue pending = queue;
            if (pending != null && isCancelled()) pending.dirty.set(true);
        }

        @Override protected void done() {
            // 入队与 execute 返回之间也可能断线，此时不能等提交者恢复执行。
            signalCancellation();
        }
    }

    enum Result { MATCH, MISMATCH, BUSY }

    private static Result busy(ThreadPoolExecutor pool, AtomicLong reason) {
        if (pool == WORKERS) reason.incrementAndGet();
        return Result.BUSY;
    }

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
        if (budget <= 0) return busy(pool, timedOut);
        if (Thread.currentThread().isInterrupted()) return busy(pool, cancelled);
        long start = System.nanoTime();
        var task = new Verification(pool, () -> {
            // 载体调度落后时，调用方的超时回调也可能尚未执行。过期排队项不再占用昂贵校验。
            long begin = System.nanoTime();
            if (begin - start >= budget) return null;
            if (pool != WORKERS) return BCrypt.checkpw(password, encoded);
            long elapsed = begin - start;
            waitTotal.addAndGet(elapsed);
            maxWait.accumulateAndGet(elapsed, Math::max);
            if (input != null) guarded.incrementAndGet();
            started.incrementAndGet();
            peakRunning.accumulateAndGet(running.incrementAndGet(), Math::max);
            try {
                long used;
                boolean result;
                if (SERVICE != null) {
                    var reply = SERVICE.check(password, encoded, budget - (System.nanoTime() - start),
                            () -> input != null && input.shuttingDown());
                    result = reply.matched();
                    used = reply.cpuNanos();
                } else {
                    long cpu = CPU.isCurrentThreadCpuTimeSupported() ? CPU.getCurrentThreadCpuTime() : -1;
                    result = BCrypt.checkpw(password, encoded);
                    used = cpu < 0 ? -1 : CPU.getCurrentThreadCpuTime() - cpu;
                }
                if (used >= 0) {
                    cpuNanos.addAndGet(used);
                    cpuSamples.incrementAndGet();
                }
                return result;
            } finally {
                workNanos.addAndGet(System.nanoTime() - begin);
                running.decrementAndGet();
                completed.incrementAndGet();
            }
        });
        if (input != null && !input.beginLoginVerification(task)) return busy(pool, cancelled);

        Result outcome;
        boolean active;
        try {
            if (task.isCancelled()) return busy(pool, cancelled);
            pool.execute(task);
            task.submitted();
            if (pool == WORKERS) peakQueued.accumulateAndGet(pool.getQueue().size(), Math::max);
            long remaining = budget - (System.nanoTime() - start);
            if (remaining <= 0) return busy(pool, timedOut);
            Boolean match = task.get(remaining, TimeUnit.NANOSECONDS);
            if (match == null || System.nanoTime() - start >= budget) return busy(pool, timedOut);
            if (Thread.currentThread().isInterrupted()) return busy(pool, cancelled);
            outcome = match ? Result.MATCH : Result.MISMATCH;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return busy(pool, cancelled);
        } catch (RejectedExecutionException unavailable) {
            // 确定没有入队，finally 取消本地任务时不触发下一次满载扫描。
            task.queue = null;
            return busy(pool, rejected);
        } catch (CancellationException disconnected) {
            return busy(pool, cancelled);
        } catch (TimeoutException expired) {
            return busy(pool, timedOut);
        } catch (ExecutionException error) {
            return busy(pool, failed);
        } finally {
            // 在途纯校验不持有连接。仅短队列直接移除，大队列由消费者跳过或在满载时批量回收。
            if (!task.isDone()) task.cancel(false);
            // 开启借核时由工作线程跳过已取消任务，让最后一项仍触发 afterExecute。
            if ((pool != WORKERS || CPU_PLAN.lend() == 0) && task.isCancelled() && task.submitted
                    && (task.queue == null || task.queue.size() <= THREADS)) {
                pool.remove(task);
            }
            active = input == null || input.finishLoginVerification(task);
        }
        return active ? outcome : busy(pool, cancelled);
    }
}
