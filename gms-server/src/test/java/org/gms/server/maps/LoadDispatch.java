package org.gms.server.maps;

import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;

import java.io.IOException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;

/**
 * 压测客户端单写者。始终按原始施法编号排期，迟到只限制补发速度，不修改后续计划或样本。
 * 仅一个已编码帧在调用方等待，其余已提交帧由 Netty 持有，写完成后归还额度。
 */
final class LoadDispatch {
    static final int BURST = 32;
    static final long WINDOW = TimeUnit.MILLISECONDS.toNanos(15);
    static final int MAX_WRITES = 512;
    private static final long WRITE_TIMEOUT = TimeUnit.SECONDS.toNanos(10);
    private static final long POLL = TimeUnit.MILLISECONDS.toNanos(25);
    static final long PRECISE_GAP = TimeUnit.MICROSECONDS.toNanos(500);
    private static final long SPIN = TimeUnit.MICROSECONDS.toNanos(20);

    private final int players;
    private final boolean precise;
    private final long start, period;
    private final long[] lag;
    private final AtomicLongArray sentAt, writes;
    private final AtomicReference<Throwable> failure;
    private final BooleanSupplier stopped;
    private final LongSupplier clock;
    private final LongConsumer wait;
    private final Semaphore writable = new Semaphore(MAX_WRITES);
    private volatile int submitted;
    private long recoveryWaits, recoveryNanos, creditWaits, creditNanos;

    String waitMetrics() {
        // 只在发送者完成并通过 CountDownLatch 发布结果之后读取。
        return "recoveryWaits=" + recoveryWaits + " recoveryNs=" + recoveryNanos
                + " creditWaits=" + creditWaits + " creditNs=" + creditNanos;
    }

    LoadDispatch(int players, long start, long period, long[] lag, AtomicLongArray sentAt, AtomicLongArray writes,
                 AtomicReference<Throwable> failure, BooleanSupplier stopped) {
        this(players, start, period, lag, sentAt, writes, failure, stopped, System::nanoTime, LoadDispatch::pause, Boolean.getBoolean("maple.preciseDispatch"));
    }

    LoadDispatch(int players, long start, long period, long[] lag, AtomicLongArray sentAt, AtomicLongArray writes,
                 AtomicReference<Throwable> failure, BooleanSupplier stopped, LongSupplier clock, LongConsumer wait) {
        this(players, start, period, lag, sentAt, writes, failure, stopped, clock, wait, false);
    }

    LoadDispatch(int players, long start, long period, long[] lag, AtomicLongArray sentAt,
                         AtomicLongArray writes, AtomicReference<Throwable> failure, BooleanSupplier stopped,
                         LongSupplier clock, LongConsumer wait, boolean requested) {
        if (players < 2 || players > 1000 || period < TimeUnit.SECONDS.toNanos(1)
                || period > TimeUnit.SECONDS.toNanos(60) || lag.length != sentAt.length()
                || writes != null && writes.length() != lag.length) throw new IllegalArgumentException();
        this.players = players;
        this.precise = usePreciseClock(requested, players, period);
        this.start = start;
        this.period = period;
        this.lag = lag;
        this.sentAt = sentAt;
        this.writes = writes;
        this.failure = failure;
        this.stopped = stopped;
        this.clock = clock;
        this.wait = wait;
    }

    static boolean usePreciseClock(boolean requested, int players, long period) {
        return requested && period == TimeUnit.SECONDS.toNanos(1) && players == 1000;
    }

    boolean precise() {
        return precise;
    }

    int submitted() {
        return submitted;
    }

    long due(int index) {
        return start + period * (index / players) + period * (index % players) / players;
    }

    private static void pause(long remaining) {
        if (remaining > SPIN) LockSupport.parkNanos(remaining - SPIN);
        else Thread.onSpinWait();
    }

    private void check() throws IOException, InterruptedException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        Throwable problem = failure.get();
        if (problem != null) throw new IOException("Cast dispatch failed", problem);
        if (stopped.getAsBoolean()) throw new IOException("Stopped by parent");
    }

    private void reserve() throws IOException, InterruptedException {
        if (writable.tryAcquire()) return;
        creditWaits++;
        long began = clock.getAsLong();
        while (!writable.tryAcquire()) {
            check();
            if (clock.getAsLong() - began >= WRITE_TIMEOUT) throw new IOException("No client write progress");
            wait.accept(TimeUnit.MILLISECONDS.toNanos(1));
        }
        creditNanos += clock.getAsLong() - began;
    }

    /** 接管 frame 所有权。取消、编号错误和提交前失败时由本线程释放。 */
    void submit(int index, Channel channel, ByteBuf frame) throws IOException, InterruptedException {
        boolean reserved = false;
        boolean handed = false;
        try {
            if (index != submitted || index >= lag.length) throw new IllegalStateException("Unexpected cast index");
            long due = due(index);
            // 任意 15ms 内最多提交 32 帧。以第 32 个前驱的实际提交为界，暂停后不积攒额度。
            long earliest = due;
            if (index >= BURST) {
                long recovery = sentAt.get(index - BURST) + WINDOW;
                if (recovery - due > 0) earliest = recovery;
            }
            if (precise && index > 0) {
                // 每次最多追赶 0.5ms。连续 32 个间隔至少 16ms，避免一口气补 32 帧后
                // 为等待窗口恢复而长睡，反复支付粗粒度定时器的唤醒代价。
                long spaced = sentAt.get(index - 1) + PRECISE_GAP;
                if (spaced - earliest > 0) earliest = spaced;
            }
            for (;;) {
                check();
                long remaining = earliest - clock.getAsLong();
                if (remaining <= 0) break;
                // 某些 Windows 主机暂停不足 1ms 却要等一个系统时钟周期才能唤醒。
                // 仅对明确申请独占发包线程的 1ms 时隙忙等，长等待、流控与写额度仍让出 CPU。
                if (precise && remaining <= TimeUnit.MILLISECONDS.toNanos(1)) Thread.onSpinWait();
                else if (index > 0 && earliest - due > 0 && remaining > TimeUnit.MILLISECONDS.toNanos(1)) {
                    long before = clock.getAsLong();
                    wait.accept(Math.min(POLL, remaining));
                    recoveryWaits++;
                    recoveryNanos += clock.getAsLong() - before;
                } else wait.accept(Math.min(POLL, remaining));
            }
            reserve();
            reserved = true;
            check();
            long time = clock.getAsLong();
            sentAt.set(index, time);
            lag[index] = time - due;
            var future = channel.writeAndFlush(frame);
            handed = true;
            future.addListener(write -> {
                try {
                    if (writes != null) writes.set(index, Math.max(1L, clock.getAsLong() - time));
                    if (!write.isSuccess()) failure.compareAndSet(null, write.cause());
                } finally {
                    writable.release();
                }
            });
            // 进度线程只读这个 volatile 发布的前缀，不会对尚未填写的迟发值排序。
            submitted = index + 1;
        } finally {
            if (!handed) {
                if (reserved) writable.release();
                if (frame.refCnt() > 0) frame.release();
            }
        }
    }
}
