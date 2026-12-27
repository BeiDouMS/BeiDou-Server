package org.gms.server.hunt;

import java.lang.ref.WeakReference;

/** 0x37AC v1。准入只给本次在线角色使用，不能代替普通攻击和道具判定。 */
public final class HuntRules {
    public static final int VERSION = 1;
    public static final int CHECK = 0, START = 1, PULSE = 2, RELEASE = 3, REVOKE = 4;
    public static final int FIXED = 1, PATROL = 2, GATHER = 3;
    // C→S bit1 表示重获同轮许可；S→C bit1 表示本场磁珠由联动新建。
    public static final int MANUAL = 1, RESUME = 2, CREATED = 2;
    public static final int OK = 0, DISABLED = 1, DENIED = 2, MODE = 3, MAP = 4, OCCUPIED = 5,
            OTHER_ORB = 6, ORB_OFF = 7, ORB_DENIED = 8, NO_ITEM = 9, COOLDOWN = 10, POSITION = 11,
            CONFIRM = 12, CLOSE_MANUAL = 13, TIMEOUT = 14, INVALID = 15, PLAYER = 16,
            EXPIRED = 17, ORB_ENDED = 18, BUSY = 19, BAD_REQUEST = 20;
    static final long LEASE_MS = 10_000;
    private static final long CONFIRM_MS = 30_000;

    private HuntRules() {}

    // 只保存地面坐标和平台编号，暂停不能把被击退后的位置变成本轮新起点。
    record Ground(int x, int y, int foothold) {}

    public record Request(int version, int op, int mode, int flags, int requestId, int sessionId,
                          int mapId, int minutes) {
        public boolean valid() {
            if (version != VERSION || op < CHECK || op > RELEASE || mode < FIXED || mode > GATHER
                    || requestId <= 0 || sessionId < 0 || mapId < 0
                    || (flags & ~(MANUAL | RESUME)) != 0 || (manual() && mode != GATHER)
                    || (op == CHECK && flags == MANUAL)) {
                return false;
            }
            if (minutes != 0 && minutes != 30 && minutes != 60 && minutes != 120) return false;
            return switch (op) {
                case CHECK, START -> sessionId == 0;
                case PULSE -> sessionId != 0;
                default -> true;
            };
        }

        boolean manual() { return (flags & MANUAL) != 0; }
        boolean resume() { return (flags & RESUME) != 0; }

        boolean matches(Request started, int activeId) {
            return requestId == started.requestId && mapId == started.mapId && mode == started.mode
                    && flags == started.flags
                    && (sessionId == activeId || (sessionId == 0 && (op == RELEASE || op == START)));
        }
    }

    /** 每个连接独立递增。释放先到也消耗启动号，旧包不能重新开启。 */
    static final class Requests {
        private int high;
        private WeakReference<Object> offered = new WeakReference<>(null);
        private Paused paused;
        private long offeredUntil;

        synchronized boolean accept(int id) {
            if (id <= high) return false;
            high = id;
            return true;
        }

        synchronized void cancel(int id) {
            high = Math.max(high, id);
            if (id == high) offered.clear();
        }

        synchronized void offer(Object manual, long now) {
            offered = new WeakReference<>(manual);
            offeredUntil = now + CONFIRM_MS;
        }

        synchronized boolean confirmed(Object manual, long now) {
            return manual != null && offered.get() == manual && now < offeredUntil;
        }

        // 不持有角色、地图、磁珠或定时任务的强引用。每条连接只记最近一次有效释放。
        private record Paused(WeakReference<Object> player, WeakReference<Object> map, WeakReference<Object> orb,
                              Request prior, long started, long end, Ground home) {}

        synchronized void rememberReleased(Object player, Object map, Object manual, Request prior, Lease lease) {
            paused = new Paused(new WeakReference<>(player), new WeakReference<>(map), new WeakReference<>(manual),
                    prior, lease.started, lease.end, lease.home);
            offered.clear();
        }

        synchronized void committed() {
            paused = null;
            offered.clear();
        }

        /** 预检和启动均验证原连接、角色、地图实例、玩法和磁珠来源，恢复不能重置截止时间。 */
        synchronized int checkResume(Request request, Object player, Object map, Object current, Lease next, long now) {
            if (request.op() == CHECK) offered.clear();
            if (!request.resume()) return OK;
            if (paused == null || paused.player.get() != player || paused.map.get() != map
                    || paused.prior.mapId != request.mapId || paused.prior.mode != request.mode
                    || paused.prior.manual() != request.manual()) return INVALID;
            if (request.manual() && (current == null || paused.orb.get() != current)) {
                offered.clear();
                return ORB_ENDED;
            }
            if (request.mode == GATHER && !request.manual() && current != null) return CLOSE_MANUAL;
            next.started = paused.started;
            next.end = earlier(paused.end, deadline(paused.started, request.minutes));
            next.home = paused.home;
            return next.end != 0 && now >= next.end ? EXPIRED : OK;
        }
    }

    /** 允许对象已移出的正常离图通知，拒绝同 ID 的旧连接迟到通知。 */
    public static boolean ownsVisit(int owner, int character, Object leaving, Object present) {
        return owner == character && leaving != null && (present == null || present == leaving);
    }

    static int orbConflict(int mode, boolean hasOrb, boolean own) {
        if (!hasOrb) return OK;
        if (!own) return OTHER_ORB;
        return mode == GATHER ? OK : CLOSE_MANUAL;
    }

    static int association(boolean existing, boolean wantsManual, boolean confirmed) {
        if (!existing) return wantsManual ? ORB_ENDED : OK;
        return wantsManual && confirmed ? OK : CONFIRM;
    }

    static long deadline(long now, int minutes) {
        return minutes == 0 ? 0 : now + 60_000L * minutes;
    }

    static long earlier(long a, long b) {
        if (a == 0 || b == 0) return Math.max(a, b);
        return Math.min(a, b);
    }

    static int seconds(long end, long now) {
        return end == 0 ? 0 : (int) Math.max(1, Math.min(Integer.MAX_VALUE, (end - now + 999) / 1000));
    }

    // 心跳只续连接，不刷新磁珠的战斗活跃时间和最终截止时间。
    static final class Lease {
        private long started;
        private long end;
        private long lastPulse;
        Ground home;
        Ground anchor;
        long airborneSince = Long.MIN_VALUE;

        Lease(long now, long tick, int minutes) {
            started = now;
            end = deadline(now, minutes);
            lastPulse = tick;
        }

        int check(long now, long tick, int maxMinutes, long orbEnd) {
            end = earlier(end, earlier(deadline(started, maxMinutes), orbEnd));
            if (end != 0 && now >= end) return EXPIRED;
            return tick - lastPulse >= LEASE_MS ? TIMEOUT : OK;
        }

        void pulse(long tick) { lastPulse = tick; }
        long end() { return end; }
    }
}
