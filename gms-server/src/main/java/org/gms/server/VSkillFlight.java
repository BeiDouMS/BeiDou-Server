package org.gms.server;

import java.awt.Point;
import java.awt.geom.Rectangle2D;
import java.util.List;

import static org.gms.server.VSkillPattern.*;

/**
 * shootobj 只接收方向。位置由施放时的服务端锚点、moveList 和单调时间计算。
 * 083 不含高版本飞行器时钟，双方按每 30ms 移动 v 像素插值。
 */
final class VSkillFlight {
    // 282 shootobj p1：起点停留 60ms 后移动 1300px。与 SPHERE 一样按每 30ms 前进 v 像素。
    static final int CANNON_TRAVEL = 1300 * 30 / 2;
    private final VSkillPattern pattern;
    private final long launch;
    private final int travel;
    private final int halfWidth;
    private final int halfHeight;
    private final Point from;
    private final Point to;
    private long previous;
    private long slowUntil;
    private double distanceTime;
    private Point last;
    private Point current;
    private boolean stopped;
    private boolean returning;
    private boolean done;
    private final java.util.Map<Integer, Long> boltRetry = new java.util.HashMap<>();

    VSkillFlight(VSkillPattern pattern, Point anchor, boolean left, int vertical, long start) {
        this.pattern = pattern;
        this.launch = start + pattern.prepare;
        this.previous = launch;
        int sign = left ? -1 : 1;
        from = new Point(anchor);
        to = new Point();
        switch (pattern) {
            case BOLT -> {
                from.translate(160 * sign, -45);
                to.setLocation(1050 * sign, 0);
                travel = 450;
                halfWidth = 250;
                halfHeight = 130;
            }
            case SPEAR -> {
                from.translate(5 * sign, -63);
                to.setLocation((vertical == 0 ? 1000 : 707) * sign, vertical * 707);
                travel = 300;
                halfWidth = 140;
                halfHeight = 110;
            }
            case SHURIKEN -> {
                from.translate(180 * sign, -58);
                to.setLocation(600 * sign, 0);
                travel = 720;
                halfWidth = halfHeight = 140;
            }
            case CANNON_BALL -> {
                from.translate(180 * sign, -75);
                to.setLocation(1300 * sign, 0);
                travel = CANNON_TRAVEL;
                halfWidth = 150;
                halfHeight = 120;
            }
            case SPHERE -> {
                from.translate(180 * sign, -31);
                to.setLocation(1500 * sign, 0);
                travel = 11_250;
                halfWidth = 180;
                halfHeight = 160;
            }
            case ORBITAL -> {
                from.translate(150 * sign, -25);
                to.setLocation(vertical == 0 ? 550 * sign : 0, vertical == 0 ? -25 : vertical * 550);
                travel = 1100;
                halfWidth = halfHeight = 50;
            }
            case TORNADO -> {
                from.translate(0, -185);
                to.setLocation(550 * sign, 0);
                travel = 850; // 先在原位攻击 300ms，随后每 30ms 前进 30px。
                halfWidth = 100;
                halfHeight = 185;
            }
            default -> throw new IllegalArgumentException("No shootobj: " + pattern);
        }
        to.translate(from.x, from.y);
        last = current = from;
    }

    List<Point> destination() {
        return List.of(new Point(to));
    }

    Point position() {
        return new Point(current);
    }

    boolean overlaps(Point point) {
        return new Rectangle2D.Double(point.x - halfWidth, point.y - halfHeight,
                halfWidth * 2, halfHeight * 2).intersectsLine(last.x, last.y, current.x, current.y);
    }

    // 能量弩矢的第二次伤害按首次接触时间加 390ms，不能随 100ms 扫描间隔重放。
    boolean boltTarget(int oid, Point point) {
        Long due = boltRetry.get(oid);
        if (due != null) return due <= previous;
        return previous <= launch + travel && boltRetry.size() < 10 && overlaps(point);
    }

    void boltLanded(int oid) {
        boltRetry.compute(oid, (ignored, due) -> due == null ? previous + 390 : Long.MAX_VALUE);
    }

    boolean pendingBolt() {
        return boltRetry.values().stream().anyMatch(due -> due != Long.MAX_VALUE);
    }

    long nextBolt() {
        long wake = done ? Long.MAX_VALUE : Math.min(launch + travel, previous + 100);
        for (long due : boltRetry.values()) if (due > previous) wake = Math.min(wake, due);
        return wake;
    }

    boolean stopped() {
        return stopped;
    }

    boolean done() {
        return done;
    }

    void slowed(long now) {
        slowUntil = now + 1000;
    }

    boolean freeze(long now) {
        if (pattern != SHURIKEN || stopped || now < launch + 210 || now >= launch + travel) return false;
        current = interpolate((now - launch) / (double) travel);
        stopped = true;
        return true;
    }

    private Point interpolate(double ratio) {
        return new Point(from.x + (int) Math.round((to.x - from.x) * ratio),
                from.y + (int) Math.round((to.y - from.y) * ratio));
    }

    /** true 表示恰好到达折返或停驻点，与结算共用同一个锚点。 */
    boolean advance(long now, Point owner) {
        last = current;
        if (stopped) return false;
        long dt = Math.max(0, now - previous);
        distanceTime += dt - Math.clamp(slowUntil - previous, 0L, dt) * 0.5;
        previous = now;
        if (returning) {
            double distance = current.distance(owner);
            double fraction = distance == 0 ? 1 : Math.min(1, dt * 0.5 / distance);
            current = new Point(current.x + (int) Math.round((owner.x - current.x) * fraction),
                    current.y + (int) Math.round((owner.y - current.y) * fraction));
            done = fraction >= 1;
            return false;
        }
        int wait = pattern == TORNADO ? 300 : 0;
        current = interpolate(Math.clamp((distanceTime - wait) / (travel - wait), 0, 1));
        if (distanceTime < travel) return false;
        if (pattern == SHURIKEN) return stopped = true;
        if (pattern == ORBITAL) return returning = true;
        done = true;
        return false;
    }

    long next(long at) {
        if (stopped) return at + 180;
        if (returning || done || pattern == SPHERE) return at + pattern.interval;
        return Math.min(launch + travel, at + pattern.interval);
    }
}
