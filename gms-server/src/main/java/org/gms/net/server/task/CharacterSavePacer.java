package org.gms.net.server.task;

import org.gms.service.CharacterDataStore;

import java.util.ArrayDeque;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;

/**
 * 后台存档共用的放行时钟。完整保存占用较长间隔，等待数据库时还受并行额度限制。
 * 仅连续同类任务允许折抵本次迟醒，停顿和空闲均不积攒额度。交易和退出存档不经过本类。
 */
public final class CharacterSavePacer {
    // JDBC 在途超过四个间隔时允许重叠，避免慢事务挡住所有后继。
    // 全服共享，默认 24 连接的业务池至少保留 16 个给其他任务。
    public static final int MAX_IN_FLIGHT = 8;
    public static final int MAX_FULL = 4;
    private static final double WINDOW_SHARE = 0.93;
    private static final long SECOND = TimeUnit.SECONDS.toNanos(1);
    private static final int FULL_PER_SECOND = 8;
    private static final int DELTA_PERIOD = 4;
    private static final long MAX_CORRECTION = TimeUnit.MILLISECONDS.toNanos(12);
    private static final long MIN_DELTA = TimeUnit.MILLISECONDS.toNanos(24);
    private static final long ADMISSION_RESERVE = TimeUnit.MILLISECONDS.toNanos(8);
    // 非队首由交接信号唤醒，超时只用于发现外部取消。队首短睡眠后重读单调时钟。
    private static final long POLL = TimeUnit.MILLISECONDS.toNanos(500);
    private static final long HEAD_POLL = TimeUnit.MILLISECONDS.toNanos(30);

    interface Clock {
        long now();
        void sleep(long nanos) throws InterruptedException;
    }

    private static final Clock SYSTEM = new Clock() {
        @Override public long now() { return System.nanoTime(); }
        @Override public void sleep(long nanos) throws InterruptedException { TimeUnit.NANOSECONDS.sleep(nanos); }
    };

    // 排队顺序由 waiting 决定，不在同一把锁上再排一次公平队列。
    private final ReentrantLock lock = new ReentrantLock();
    private final ArrayDeque<Slot> waiting = new ArrayDeque<>();
    private final long fullGap;
    private final long warmupGap;
    private final long deltaGap;
    private final long alternateGap;
    private final Clock clock;
    private enum Cost { FULL, BASELINE, DELTA }
    private final boolean compensate;
    // 只记实际放行，取消、候队和 JDBC 完成均不推进这个窗口。
    private final long[] fullAdmissions = new long[FULL_PER_SECOND];
    private int oldestFull;
    private boolean fullWindow;
    private Cost previous;
    private long correction;
    private int deltaPhase;
    private long next;
    private int active;
    private int activeFull;

    /**
     * 千人联测中，完整保存和强制存档后首次增量的每秒表写入均远高于普通增量。
     * 完整存档和首次重建的目标间隔为 125ms 和 78.125ms，任意连续一秒分别最多启动 8、13 个。
     * 这里限制工作开始，数据库仍可能集中完成。普通增量每四次占用 2、2、2、3 个
     * 15.625ms 时钟刻度，均值 35.15625ms，避免重写错峰拖长整轮普通存档。
     */
    public CharacterSavePacer() {
        this(SYSTEM);
    }

    CharacterSavePacer(Clock clock) {
        this(SECOND / FULL_PER_SECOND, 5 * SECOND / 64, SECOND / 32, 3 * SECOND / 64, clock, true);
    }

    private CharacterSavePacer(long fullGap, long deltaGap) {
        this(fullGap, deltaGap, deltaGap, deltaGap, SYSTEM, false);
    }

    private CharacterSavePacer(long fullGap, long warmupGap, long deltaGap, long alternateGap,
                               Clock clock, boolean compensate) {
        this.fullGap = fullGap;
        this.warmupGap = warmupGap;
        this.deltaGap = deltaGap;
        this.alternateGap = alternateGap;
        this.clock = clock;
        this.compensate = compensate;
    }

    public static CharacterSavePacer perSecond(int full, int incremental) {
        if (full <= 0 || incremental <= 0) throw new IllegalArgumentException();
        return new CharacterSavePacer(Math.ceilDiv(SECOND, full), Math.ceilDiv(SECOND, incremental));
    }

    /**
     * 固定工作量的对照场景。按全量与增量约 5:3 的表写成本分配 93% 的时间窗口。
     * 剩余时间留给调度与最后一批提交；服务慢时允许延长，不跳过角色也不加速追赶。
     */
    public static CharacterSavePacer forWindow(long windowNanos, int count, int full) {
        if (windowNanos <= 0 || count <= 0 || full < 0 || full > count) throw new IllegalArgumentException();
        double unit = windowNanos * WINDOW_SHARE / (5L * full + 3L * (count - full));
        return new CharacterSavePacer((long) Math.ceil(5 * unit), (long) Math.ceil(3 * unit));
    }

    /** 从空基线开始，首尾显式全量、中间按角色周期校正的预计完整存档数。 */
    public static int fullCount(int players, int passes, boolean fullOnly) {
        if (players < 0 || passes < 0) throw new IllegalArgumentException();
        int full = fullOnly || passes < 2 ? passes : 2 + (passes - 2) / CharacterDataStore.Details.FULL_INTERVAL;
        return Math.multiplyExact(players, full);
    }

    /**
     * 多轮存档的第 pass 轮（从 0 开始）最早启动偏移。仅在每轮开头等待，不额外投递定时任务。
     * 先按每次准入一段定时误差和末尾 7% 的提交余量留出时间，剩余空闲才按成本分配。
     * 窗口本来就不够时不追加等待，不会提速补发。每次实际保存仍必须调用 acquire。
     */
    public long passOffsetNanos(long windowNanos, int players, int passes, int pass, boolean fullOnly) {
        if (windowNanos <= 0 || players <= 0 || pass < 0 || pass >= passes) throw new IllegalArgumentException();
        int count = Math.multiplyExact(players, passes);
        // 首轮强制保存不保留容器快照。仅第二轮为增量时计一次重写，周期校正仍属于自动保存。
        int warmup = !fullOnly && passes > 2 ? players : 0;
        long total = cost(count, fullCount(players, passes, fullOnly), warmup);
        // 把当前轮当作显式末轮，然后扣掉这一整轮，得到之前已安排的完整保存数。
        int earlierFull = fullCount(players, pass + 1, fullOnly) - players;
        long prefix = cost(players * pass, earlierFull, pass >= 2 ? warmup : 0);
        // 紧凑窗口不能把早期空闲都分给轮间等待，后续 JVM / JDBC 停顿可能消耗这些余量。
        long spare = Math.max(0L, (long) (windowNanos * WINDOW_SHARE) - total);
        long slack = Math.max(0L, spare - count * ADMISSION_RESERVE);
        return prefix + Math.round(slack * ((double) prefix / total));
    }

    private long cost(int count, int full, int warmup) {
        int normal = count - full - warmup;
        long heavy = Math.addExact(Math.multiplyExact(fullGap, full), Math.multiplyExact(warmupGap, warmup));
        int longer = normal / DELTA_PERIOD;
        long light = Math.addExact(Math.multiplyExact(deltaGap, normal - longer),
                Math.multiplyExact(alternateGap, longer));
        return Math.addExact(heavy, light);
    }

    public Slot acquire(boolean full, BooleanSupplier cancelled) throws InterruptedException {
        return acquire(full, false, cancelled);
    }

    /** 取消信号须为无阻塞查询。返回 null 表示放行之前已取消，不占用名额或改变节奏。 */
    public Slot acquire(boolean full, boolean warmup, BooleanSupplier cancelled) throws InterruptedException {
        var slot = new Slot(full);
        Cost cost = full ? Cost.FULL : warmup ? Cost.BASELINE : Cost.DELTA;
        boolean waited = false;
        lock.lockInterruptibly();
        try {
            waiting.addLast(slot);
            while (!cancelled.getAsBoolean()) {
                // 条件变量已发出信号、尚未重新取得锁时被中断，await 可能正常返回并保留中断标志。
                if (Thread.interrupted()) throw new InterruptedException();
                // 仅下一位能执行的任务等待精确截止时间。其他等待者只需定期检查取消。
                if (eligible() != slot) {
                    waited = false;
                    slot.turn.awaitNanos(POLL);
                    continue;
                }
                long now = clock.now();
                boolean same = previous == cost;
                long remaining = previous == null ? 0 : next - now - (same ? correction : 0);
                if (full && fullWindow) {
                    // 一秒刚好容纳八段全量间隔。再短的迟醒折抵也不能提前第九次真实启动。
                    remaining = Math.max(remaining, fullAdmissions[oldestFull] + SECOND - now);
                }
                if (remaining <= 0) {
                    active++;
                    if (full) activeFull++;
                    slot.admitted = now;
                    long gap = gapNanos(full, warmup, deltaPhase);
                    if (compensate && full) {
                        fullAdmissions[oldestFull] = now;
                        if (++oldestFull == fullAdmissions.length) {
                            oldestFull = 0;
                            fullWindow = true;
                        }
                    }
                    // 只用实等本次有效截止后的迟醒，下一次不同类时也不折抵。13 段基线或
                    // 29 段增量的名义间隔至少 1015.625ms，区间外最多带入 12ms。
                    correction = compensate && same && waited
                            ? Math.min(-remaining, Math.min(MAX_CORRECTION, gap - MIN_DELTA)) : 0;
                    next = now + gap;
                    previous = cost;
                    if (cost == Cost.DELTA) deltaPhase = (deltaPhase + 1) % DELTA_PERIOD;
                    return slot;
                }
                slot.timing = true;
                long deadline = next;
                try {
                    // 不在条件队列里做精确定时。重负载下长等待结束后重新排队会放大调度误差。
                    // 释放锁让关闭、取消和归还可以继续。醒来后必须重新核对资格和截止时间。
                    lock.unlock();
                    try {
                        // 计时只负责取消轮询，不必按每次准入的预算余量反复唤醒。
                        clock.sleep(Math.min(remaining, HEAD_POLL));
                    } finally {
                        lock.lock();
                    }
                    // 等待时更早的全量任务可能先获得空位，不能折抵别人的准入延迟。
                    waited = next == deadline;
                } finally {
                    slot.timing = false;
                }
            }
            return null;
        } finally {
            waiting.remove(slot);
            handoff();
            lock.unlock();
        }
    }

    // 按等待次序放行；完整保存已满时，增量不必排在等待完整额度的任务之后。
    private Slot eligible() {
        if (active >= MAX_IN_FLIGHT) return null;
        for (var candidate : waiting) {
            if (!candidate.full || activeFull < MAX_FULL) return candidate;
        }
        return null;
    }

    // 在入场、取消、被中断或释放后重新选择。若同一等待者已在计时，提前唤醒只会重复挂起。
    private void handoff() {
        Slot candidate = eligible();
        if (candidate != null && !candidate.timing) candidate.turn.signal();
    }

    long gapNanos(boolean full) {
        return gapNanos(full, false, 0);
    }

    long gapNanos(boolean full, boolean warmup, int deltaIndex) {
        if (full) return fullGap;
        if (warmup) return warmupGap;
        return deltaIndex % DELTA_PERIOD == DELTA_PERIOD - 1 ? alternateGap : deltaGap;
    }

    public final class Slot implements AutoCloseable {
        private final boolean full;
        private final Condition turn = lock.newCondition();
        private boolean timing;
        private long admitted;
        private boolean released;

        private Slot(boolean full) {
            this.full = full;
        }

        public long admittedNanos() {
            return admitted;
        }

        @Override public void close() {
            lock.lock();
            try {
                if (released) return;
                released = true;
                active--;
                if (full) activeFull--;
                handoff();
            } finally {
                lock.unlock();
            }
        }
    }
}
