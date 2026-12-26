package org.gms.server.maps;

import io.netty.channel.EventLoopGroup;
import io.netty.util.concurrent.EventExecutor;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.stream.StreamSupport;

/**
 * 仅在诊断时运行。用独立定时线程测自身唤醒延误与 Netty 入队到执行的时间。
 * 每个循环至多一条未执行的探针。墙钟桶与计划施法桶分别报告，不能逐包相减。
 */
final class SplitPulse implements AutoCloseable {
    private static final long PERIOD = TimeUnit.MILLISECONDS.toNanos(200);
    private static final long BLOCK = TimeUnit.SECONDS.toNanos(30);
    private final ScheduledExecutorService clock = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("split-pulse").factory());
    private final List<GarbageCollectorMXBean> collectors = ManagementFactory.getGarbageCollectorMXBeans();
    private final List<EventExecutor> loops;
    private final AtomicReference<RuntimeException> error = new AtomicReference<>();
    private final AtomicIntegerArray pending, responses;
    private final AtomicLongArray worst;
    private final long[] late, gc;
    private final long start, duration;
    private final String side;
    private long previous, lastGc = Long.MIN_VALUE;
    private boolean finished;

    SplitPulse(String side, EventLoopGroup group, long start, long duration) {
        this.side = side;
        this.start = start;
        this.duration = duration;
        this.loops = StreamSupport.stream(group.spliterator(), false).toList();
        int size = Math.toIntExact(Math.ceilDiv(duration, BLOCK));
        pending = new AtomicIntegerArray(loops.size());
        responses = new AtomicIntegerArray(size);
        worst = new AtomicLongArray(size);
        late = new long[size];
        gc = new long[size];
        Arrays.fill(gc, -1);
        long delay = Math.max(0, start - System.nanoTime());
        clock.scheduleWithFixedDelay(this::sample, delay, PERIOD, TimeUnit.NANOSECONDS);
    }

    private long collections() {
        long sum = 0;
        for (var collector : collectors) {
            long value = collector.getCollectionTime();
            if (value < 0) return -1;
            sum += value;
        }
        return sum;
    }

    private void sampleGc(int index) {
        long current = collections();
        if (lastGc >= 0 && current >= lastGc) gc[index] = Math.max(0, gc[index]) + current - lastGc;
        lastGc = current;
    }

    private void sample() {
        long now = System.nanoTime();
        long elapsed = now - start;
        if (elapsed < 0 || finished) return;
        int index = (int) Math.min(late.length - 1, elapsed / BLOCK);
        try {
            sampleGc(index);
            if (elapsed >= duration) {
                finished = true;
                return;
            }
            long due = previous == 0 ? start : previous + PERIOD;
            late[index] = Math.max(late[index], now - due);
            previous = now;
            for (int i = 0; i < loops.size(); i++) {
                if (!pending.compareAndSet(i, 0, 1)) continue;
                int loop = i;
                long sent = System.nanoTime();
                loops.get(i).execute(() -> {
                    worst.accumulateAndGet(index, System.nanoTime() - sent, Math::max);
                    responses.incrementAndGet(index);
                    pending.set(loop, 0);
                });
            }
        } catch (RuntimeException problem) {
            error.compareAndSet(null, problem);
        }
    }

    private int outstanding() {
        int count = 0;
        for (int i = 0; i < pending.length(); i++) count += pending.get(i);
        return count;
    }

    @Override public void close() {
        clock.shutdownNow();
        clock.close();
        if (error.get() != null) throw error.get();
        if (!finished && previous != 0) {
            int bucket = (int) Math.min(late.length - 1, (System.nanoTime() - start) / BLOCK);
            sampleGc(bucket);
        }
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (outstanding() != 0 && System.nanoTime() < until && !Thread.currentThread().isInterrupted()) {
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(1));
        }
        System.out.printf(Locale.ROOT, "%s_PROBE_END outstanding=%d%n", side, outstanding());
        for (int i = 0; i < late.length; i++) {
            System.out.printf(Locale.ROOT,
                    "%s_PULSE bucket=%d probes=%d clockLateMaxMs=%.3f loopMaxMs=%.3f gcMs=%d%n",
                    side, i + 1, responses.get(i), late[i] / 1e6, worst.get(i) / 1e6, gc[i]);
        }
    }
}
