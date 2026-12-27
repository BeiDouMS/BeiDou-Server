package org.gms.server.maps;

import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;

import java.io.IOException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.IntFunction;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;

/**
 * 压测客户端单写者。始终按原始施法编号排期，迟到只限制补发速度，不修改后续计划或样本。
 * 精确模式由单个生产者按顺序预编码，提交时间仍在实际交给 Netty 前记录。
 */
final class LoadDispatch {
    static final int BURST = 32;
    static final long WINDOW = TimeUnit.MILLISECONDS.toNanos(15);
    static final int MAX_WRITES = 512;
    private static final long WRITE_TIMEOUT = TimeUnit.SECONDS.toNanos(10);
    private static final long POLL = TimeUnit.MILLISECONDS.toNanos(25);
    static final long REFILL = TimeUnit.MICROSECONDS.toNanos(500);
    static final int CAPACITY = 16;
    // 观测到最大发送迟到 376.7 ms。按满桶补发为编码线程留出 400 ms 调度余量：
    // 首次归还一批时仍有 832 帧，覆盖 16 + 400 ms / 0.5 ms，环容量小于每轮千帧。
    static final int REFILL_BATCH = 64;
    static final int LOOKAHEAD = 14 * REFILL_BATCH;
    static final String PROFILE = "quota=" + CAPACITY + " refillNs=" + REFILL + " lookahead=" + LOOKAHEAD
            + " readMax=" + LoadDecode.BLOCK + " readChunks=1 decodeLimit=" + LoadDecode.LIMIT;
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
    // 每个方向固定一个线程。按原来的 64 帧归还容量，扩大储备不改变稳态唤醒频率。
    private final AtomicReferenceArray<ByteBuf> prepared;
    private final Semaphore space = new Semaphore(LOOKAHEAD), available = new Semaphore(0);
    private volatile boolean closed;
    // 报告线程每 30 秒读取独立的累计指标，超时也需要能看到最晚一次采样。
    private volatile long prepareWaits, maxPrepareWait, maxSubmit, maxWake, longGaps, largestGap;
    private volatile long creditWaits;
    private long nextSlot;
    private long recoveryWaits, recoveryNanos, creditNanos;

    String progressMetrics() {
        return pipelineMetrics() + " pendingCreditWaits=" + creditWaits + " gapsAtLeast10ms=" + longGaps
                + " largestGapNs=" + largestGap;
    }

    String pipelineMetrics() {
        return "lookahead=" + (precise ? LOOKAHEAD : 0) + " prepareWaits=" + prepareWaits
                + " maxPrepareWaitNs=" + maxPrepareWait + " maxSubmitNs=" + maxSubmit + " maxWakeNs=" + maxWake;
    }

    // 获取额度后才创建 ByteBuf。异常直接结束本次联测，不可跳过已推进协议状态的帧。
    void encodeAhead(IntFunction<ByteBuf> encode) throws InterruptedException, IOException {
        if (!precise) throw new IllegalStateException();
        for (int i = 0; i < lag.length; i++) {
            while (!space.tryAcquire(POLL, TimeUnit.NANOSECONDS)) check();
            check();
            ByteBuf frame = encode.apply(i);
            int slot = i % LOOKAHEAD;
            prepared.set(slot, frame);
            if (closed) {
                discard(slot);
                throw new IOException("Dispatch closed");
            }
            available.release();
        }
    }

    ByteBuf nextFrame(int index) throws InterruptedException, IOException {
        if (!precise || index != submitted || index >= lag.length) throw new IllegalStateException();
        check();
        if (!available.tryAcquire()) {
            long before = System.nanoTime();
            while (!available.tryAcquire(POLL, TimeUnit.NANOSECONDS)) check();
            if (index > 0) {
                prepareWaits++;
                maxPrepareWait = Math.max(maxPrepareWait, System.nanoTime() - before);
            }
        }
        ByteBuf frame = prepared.getAndSet(index % LOOKAHEAD, null);
        if (frame == null) throw new IOException("Dispatch closed");
        if ((index + 1) % REFILL_BATCH == 0) space.release(REFILL_BATCH);
        return frame;
    }

    private void discard(int slot) {
        ByteBuf frame = prepared.getAndSet(slot, null);
        if (frame != null) frame.release();
    }

    void closePrepared() {
        closed = true;
        // 与正在交接的发送者、生产者竞争同一个槽，只有实际取走帧的一方负责释放。
        for (int slot = 0; slot < prepared.length(); slot++) discard(slot);
    }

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
        this.prepared = new AtomicReferenceArray<>(precise ? LOOKAHEAD : 0);
        this.start = start;
        this.nextSlot = start;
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

    int writerPriority() {
        return precise ? Thread.NORM_PRIORITY + 2 : Thread.NORM_PRIORITY;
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
        if (closed || stopped.getAsBoolean()) throw new IOException("Stopped by parent");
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

    /** 按提交时间回放完整轨迹。用余额法复核，不复用调度使用的时间戳递推。 */
    void verifySchedule() {
        if (!precise) return;
        long balance = CAPACITY * REFILL;
        for (int i = 0; i < submitted; i++) {
            long time = sentAt.get(i);
            long gap = i == 0 ? 0 : time - sentAt.get(i - 1);
            balance = Math.min(CAPACITY * REFILL, balance + gap) - REFILL;
            if (balance < 0 || gap < 0 || time - due(i) < 0
                    || i >= BURST && time - sentAt.get(i - BURST) < WINDOW) {
                throw new AssertionError("Dispatch schedule violated at " + i);
            }
        }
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
            if (precise) {
                // 单写者的令牌桶：按实际提交时钟每 0.5ms 补 1 个，最多结余 16 个。
                // 短时间失去 CPU 后允许一次补发，仍受上面的 32 帧滑窗和原计划约束。
                long eligible = nextSlot - (CAPACITY - 1) * REFILL;
                if (eligible - earliest > 0) earliest = eligible;
            }
            boolean waited = false;
            for (;;) {
                check();
                long remaining = earliest - clock.getAsLong();
                if (remaining <= 0) {
                    if (waited && index > 0) maxWake = Math.max(maxWake, -remaining);
                    break;
                }
                waited = true;
                // 某些 Windows 主机暂停不足 1ms 却要等一个系统时钟周期才能唤醒。
                // 第 1 帧的远期等待和写额度耗尽仍会让出 CPU。恢复滑窗时
                // 等待上限为 WINDOW，避免补发后再次长睡。每次循环都检查取消。
                if (precise && (index > 0 || remaining <= TimeUnit.MILLISECONDS.toNanos(1))) Thread.onSpinWait();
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
            if (precise) nextSlot = (time - nextSlot > 0 ? time : nextSlot) + REFILL;
            if (precise && index != 0) {
                long gap = time - sentAt.get(index - 1);
                if (gap >= TimeUnit.MILLISECONDS.toNanos(10)) longGaps++;
                if (gap > largestGap) largestGap = gap;
            }
            sentAt.set(index, time);
            lag[index] = time - due;
            long submitStart = precise ? System.nanoTime() : 0;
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
            if (precise) maxSubmit = Math.max(maxSubmit, System.nanoTime() - submitStart);
        } finally {
            if (!handed) {
                if (reserved) writable.release();
                if (frame.refCnt() > 0) frame.release();
            }
        }
    }
}
