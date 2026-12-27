package org.gms.server.hunt;

import org.gms.server.hunt.HuntRules.Ground;
import org.gms.server.hunt.HuntRules.Lease;
import org.gms.server.maps.Foothold;
import org.gms.server.maps.FootholdTree;

import java.awt.Point;
import java.util.function.Predicate;

/** 聚怪场次的站位保护。地面投影、起点和磁珠锚点互相独立，不跟随角色朝向。 */
final class HuntFooting {
    private static final int RETURN_X = 96, RETURN_Y = 64, AIR_HEIGHT = 80, LANDING_TOLERANCE = 4;
    private static final long AIR_MS = 1_500;

    private HuntFooting() {}

    static boolean allows(Lease lease, FootholdTree tree, Point position, Ground anchor, int offset, int radius,
                          Predicate<Point> nearPortal, boolean running, long tick) {
        if (tree == null || position == null || anchor == null || nearPortal.test(position)
                || nearPortal.test(new Point(anchor.x(), anchor.y()))) return false;
        if (running && (lease.home == null || !anchor.equals(lease.anchor))) return false;
        Foothold landing = below(tree, position.x, position.y);
        if (landing == null) return false;
        int ground = height(landing, position.x);
        long air = (long) ground - position.y;
        if (air < -LANDING_TOLERANCE || air > AIR_HEIGHT) return false;
        boolean lifted = air > LANDING_TOLERANCE;
        // 首次重新落地也先核对截止时间，连续受击、心跳及迟到的落地都不能续时。
        if (lifted && !running) return false;
        if (lease.airborneSince != Long.MIN_VALUE && tick - lease.airborneSince >= AIR_MS) return false;

        // 首次预检和启动只认同段。回位时以原站位为中心，允许向磁珠反方向被击退。
        Ground home = lease.home != null ? lease.home : new Ground(position.x, ground, landing.getId());
        if (lease.home == null && home.foothold() != anchor.foothold()) return false;
        if (Math.abs((long) position.x - home.x()) > RETURN_X
                || Math.abs((long) ground - home.y()) > RETURN_Y
                || Math.abs((long) home.x() - anchor.x()) > offset + radius
                || Math.abs((long) position.x - anchor.x()) > offset + (running ? Math.max(radius, RETURN_X) : radius))
            return false;

        Foothold origin = below(tree, home.x(), home.y());
        Foothold magnet = below(tree, anchor.x(), anchor.y());
        if (!matches(origin, home) || !matches(magnet, anchor)) return false;
        if (origin.getId() != magnet.getId()
                && !continuous(tree, origin, home, magnet, anchor.x(), nearPortal)) return false;
        if (!continuous(tree, origin, home, landing, position.x, nearPortal)) return false;

        lease.home = home;
        lease.anchor = anchor;
        if (!lifted) lease.airborneSince = Long.MIN_VALUE;
        else if (lease.airborneSince == Long.MIN_VALUE) lease.airborneSince = tick;
        return true;
    }

    private static Foothold below(FootholdTree tree, int x, int y) {
        Foothold floor = tree.findBelow(new Point(x, y - 1));
        // findBelow 在斜坡上截断小数，磁珠和角色按四舍五入落点。只接受刚好高一像素的补查结果。
        if (!walkable(floor) || height(floor, x) > y + 1) {
            Foothold edge = tree.findBelow(new Point(x, y - 2));
            if (walkable(edge) && height(edge, x) == y - 1) return edge;
        }
        return walkable(floor) ? floor : null;
    }

    private static boolean walkable(Foothold floor) {
        return floor != null && floor.getId() > 0 && floor.getX1() < floor.getX2();
    }

    private static boolean matches(Foothold floor, Ground point) {
        return floor != null && floor.getId() == point.foothold() && height(floor, point.x()) == point.y();
    }

    private static int height(Foothold floor, int x) {
        return floor.getY1() + (int) Math.round((double) (x - floor.getX1())
                * (floor.getY2() - floor.getY1()) / (floor.getX2() - floor.getX1()));
    }

    /** findBelow 只能提供候选。须同时满足双向链接、共用端点和沿途无墙、无门。 */
    private static boolean continuous(FootholdTree tree, Foothold floor, Ground home, Foothold target, int goal,
                                      Predicate<Point> nearPortal) {
        int x = home.x();
        int direction = goal > x || (goal == x && floor.getX2() == x) ? 1 : -1;
        Point probe = new Point();
        for (int hops = 0; hops < 32; hops++) {
            boolean done = floor.getId() == target.getId();
            int end = done ? goal : direction > 0 ? floor.getX2() : floor.getX1();
            if ((end - x) * direction < 0 || (goal - end) * direction < 0
                    || end < floor.getX1() || end > floor.getX2()) return false;
            for (;;) {
                probe.setLocation(x, height(floor, x));
                if (Math.abs(probe.y - home.y()) > RETURN_Y || nearPortal.test(probe)
                        || tree.findWall(probe, probe) != null) return false;
                if (x == end) break;
                x += direction;
            }
            if (done) return true;
            int link = direction > 0 ? floor.getNext() : floor.getPrev();
            if (link <= 0) return false;
            Foothold next = link == target.getId() ? target : below(tree, end + direction, probe.y);
            if (next == null || next.getId() != link || next.getId() == floor.getId()) return false;
            if (direction > 0) {
                if (next.getPrev() != floor.getId() || next.getX1() != end || next.getY1() != probe.y) return false;
            } else if (next.getNext() != floor.getId() || next.getX2() != end || next.getY2() != probe.y) return false;
            floor = next;
        }
        return false;
    }
}
