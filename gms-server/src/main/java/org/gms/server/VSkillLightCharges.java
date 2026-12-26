package org.gms.server;

import java.util.HashMap;
import java.util.Map;

/**
 * 神明惩戒的圣光是角色资源。每秒预扣一格，11 秒恢复一格，上限 5。
 * 保留一轮完全恢复所需的欠账，可跨同 JVM 的换图和短线重登。无需常驻定时器。
 */
final class VSkillLightCharges {
    private static final long PERIOD = 11_000;
    private static final int CAPACITY = 5;
    private final Map<Integer, Long> fullAt = new HashMap<>();
    private long nextSweep = Long.MIN_VALUE;

    synchronized int available(int cid, long now) {
        if (now >= nextSweep) {
            fullAt.values().removeIf(end -> end <= now);
            nextSweep = now + PERIOD;
        }
        long debt = Math.max(0, fullAt.getOrDefault(cid, now) - now);
        return Math.max(0, CAPACITY - (int) Math.ceilDiv(debt, PERIOD));
    }

    synchronized boolean consume(int cid, long now) {
        if (available(cid, now) <= 0) return false;
        fullAt.put(cid, Math.max(now, fullAt.getOrDefault(cid, now)) + PERIOD);
        return true;
    }
}
