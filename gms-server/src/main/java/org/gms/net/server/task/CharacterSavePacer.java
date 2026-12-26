package org.gms.net.server.task;

import org.gms.service.CharacterDataStore;

import java.util.ArrayDeque;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;

/**
 * 后台存档共用的放行时钟。完整保存占用较长间隔，等待数据库时还受并行额度限制。
 * 每次以实际放行时间为起点，停顿和空闲均不积攒额度。交易和退出存档不经过本类。
 */
public final class CharacterSavePacer {
    public static final int MAX_IN_FLIGHT = 4;
    public static final int MAX_FULL = 2;
    private static final long SECOND = TimeUnit.SECONDS.toNanos(1);
    private static final long POLL = TimeUnit.MILLISECONDS.toNanos(100);

    private final ReentrantLock lock = new ReentrantLock(true);
    private final Condition changed = lock.newCondition();
    private final ArrayDeque<Slot> waiting = new ArrayDeque<>();
    private final long fullGap;
    private final long deltaGap;
    private long next;
    private boolean started;
    private int active;
    private int activeFull;

    /** 全部为完整存档时最多 13 次/秒，全部为增量时最多 22 次/秒，混合时共用时间预算。 */
    public CharacterSavePacer() {
        this(Math.ceilDiv(SECOND, 13), Math.ceilDiv(SECOND, 22));
    }

    private CharacterSavePacer(long fullGap, long deltaGap) {
        this.fullGap = fullGap;
        this.deltaGap = deltaGap;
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
        double unit = windowNanos * 0.93 / (5L * full + 3L * (count - full));
        return new CharacterSavePacer((long) Math.ceil(5 * unit), (long) Math.ceil(3 * unit));
    }

    /** 从空基线开始，首尾显式全量、中间按角色周期校正的预计完整存档数。 */
    public static int fullCount(int players, int passes, boolean fullOnly) {
        if (players < 0 || passes < 0) throw new IllegalArgumentException();
        int full = fullOnly || passes < 2 ? passes : 2 + (passes - 2) / CharacterDataStore.Details.FULL_INTERVAL;
        return Math.multiplyExact(players, full);
    }

    /** 取消信号须为无阻塞查询。返回 null 表示放行之前已取消，不占用名额。 */
    public Slot acquire(boolean full, BooleanSupplier cancelled) throws InterruptedException {
        var slot = new Slot(full);
        lock.lockInterruptibly();
        try {
            waiting.addLast(slot);
            while (!cancelled.getAsBoolean()) {
                long now = System.nanoTime();
                long remaining = started ? next - now : 0;
                if (remaining <= 0 && eligible(slot)) {
                    active++;
                    if (full) activeFull++;
                    slot.admitted = now;
                    next = now + gapNanos(full);
                    started = true;
                    return slot;
                }
                changed.awaitNanos(remaining > 0 ? Math.min(remaining, POLL) : POLL);
            }
            return null;
        } finally {
            waiting.remove(slot);
            changed.signalAll();
            lock.unlock();
        }
    }

    // 按等待次序放行；完整保存已满时，增量不必排在等待完整额度的任务之后。
    private boolean eligible(Slot slot) {
        if (active >= MAX_IN_FLIGHT) return false;
        for (var candidate : waiting) {
            if (!candidate.full || activeFull < MAX_FULL) return candidate == slot;
        }
        return false;
    }

    long gapNanos(boolean full) {
        return full ? fullGap : deltaGap;
    }

    public final class Slot implements AutoCloseable {
        private final boolean full;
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
                changed.signalAll();
            } finally {
                lock.unlock();
            }
        }
    }
}
