package org.gms.server.maps;

import java.util.Locale;

/**
 * 接收方完成解码的单调时间与同一 JVM 的施法提交时刻相减。每个实例仅由一个 NIO 循环写，
 * 通过收齐屏障后才读取。固定内存直方图，不在热路径分配样本对象或打印逐帧日志。
 */
final class BroadcastTiming {
    private static final long UNIT = 125_000; // 128 ms 以内精度 0.125 ms，其后每倍 128 桶。
    private static final int BINS = 1025 + 16 * 128;
    private final long[] actual = new long[BINS], planned = new long[BINS];
    private long samples, maximum, plannedMax, over100, over200;

    static int bin(long nanos) {
        if (nanos < 0) throw new IllegalArgumentException("Negative latency");
        if (nanos == 0) return 0;
        long tick = (nanos - 1) / UNIT;
        if (tick < 1024) return (int) tick + 1;
        int scale = 63 - Long.numberOfLeadingZeros(tick) - 7;
        return Math.min(BINS - 1, 1025 + (scale - 3) * 128 + ((int) (tick >>> scale) & 127));
    }

    static long upper(int bin) {
        if (bin <= 1024) return bin * UNIT;
        if (bin == BINS - 1) return Long.MAX_VALUE;
        int n = bin - 1025;
        return ((129L + (n & 127)) << (3 + n / 128)) * UNIT;
    }

    void record(long submitted, long due, long decoded) {
        long elapsed = decoded - submitted, fromPlan = decoded - due;
        if (submitted == 0 || submitted - due < 0 || elapsed < 0 || fromPlan < elapsed) {
            throw new AssertionError("Invalid broadcast timing");
        }
        actual[bin(elapsed)]++;
        planned[bin(fromPlan)]++;
        samples++;
        if (elapsed > 100_000_000L) over100++;
        if (elapsed > 200_000_000L) over200++;
        maximum = Math.max(maximum, elapsed);
        plannedMax = Math.max(plannedMax, fromPlan);
    }

    void merge(BroadcastTiming source) {
        for (int i = 0; i < BINS; i++) {
            actual[i] += source.actual[i];
            planned[i] += source.planned[i];
        }
        samples += source.samples;
        over100 += source.over100;
        over200 += source.over200;
        maximum = Math.max(maximum, source.maximum);
        plannedMax = Math.max(plannedMax, source.plannedMax);
    }

    long quantile(int percent, boolean fromPlan) {
        if (samples == 0 || percent < 1 || percent > 100) throw new IllegalArgumentException();
        long rank = (samples * percent + 99) / 100;
        long[] values = fromPlan ? planned : actual;
        for (int i = 0; i < BINS; i++) {
            rank -= values[i];
            if (rank <= 0) return Math.min(upper(i), fromPlan ? plannedMax : maximum);
        }
        throw new AssertionError("Incomplete histogram");
    }

    String metrics(long expected) {
        if (samples != expected || samples == 0) throw new AssertionError("Broadcast count " + samples + " != " + expected);
        return String.format(Locale.ROOT, "samples=%d p50ms=%.3f p95ms=%.3f p99ms=%.3f maxMs=%.3f "
                        + "over100=%d over200=%d planned99ms=%.3f plannedMaxMs=%.3f",
                samples, quantile(50, false) / 1e6, quantile(95, false) / 1e6, quantile(99, false) / 1e6,
                maximum / 1e6, over100, over200, quantile(99, true) / 1e6, plannedMax / 1e6);
    }
}
