package org.gms.server;

/** 400051015 的冷却在开关开启时已经计时，关闭时才把未抵扣的剩余时间登记为普通冷却。 */
final class VSkillSerpent {
    private final long period;
    private long refresh;
    private int thirds;
    private int kills;

    VSkillSerpent(long start, int seconds) {
        period = seconds * 1000L;
        refresh = start + period;
    }

    void update(long now) {
        if (now < refresh) return;
        refresh += (1 + (now - refresh) / period) * period;
        thirds = 0;
        kills = 0;
    }

    boolean consume(long now, boolean boss, int defeated) {
        update(now);
        thirds += boss ? 1 : 3;
        kills += defeated;
        if (kills >= 40) {
            refresh -= 10_000L * (kills / 40);
            kills %= 40;
            update(now);
        }
        return thirds >= 300;
    }

    long remainingCooldown(long now) {
        update(now);
        return Math.max(0, refresh - now - Math.max(0, 300 - thirds) / 30 * 6000L);
    }
}
