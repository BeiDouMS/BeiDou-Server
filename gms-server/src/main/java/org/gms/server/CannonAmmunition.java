package org.gms.server;

import java.util.HashMap;
import java.util.Map;

/** 每个角色独立补充炮弹。与圣光相同，保留本进程内的欠账，切图不重置，无需额外定时器。 */
public final class CannonAmmunition {
    private final Map<Integer, Long> fullAt = new HashMap<>();
    private final int capacity;
    private final long period;
    private long sweep = Long.MIN_VALUE;

    public CannonAmmunition(int capacity, long period) {
        if (capacity < 1 || period < 1) throw new IllegalArgumentException();
        this.capacity = capacity;
        this.period = period;
    }

    public synchronized long waitMillis(int cid, long now) {
        if (now >= sweep) {
            fullAt.values().removeIf(end -> end <= now);
            sweep = now + period;
        }
        return Math.max(0L, fullAt.getOrDefault(cid, now) - now - (capacity - 1L) * period);
    }

    public synchronized boolean consume(int cid, long now) {
        if (waitMillis(cid, now) > 0) return false;
        fullAt.put(cid, Math.max(now, fullAt.getOrDefault(cid, now)) + period);
        return true;
    }
}
