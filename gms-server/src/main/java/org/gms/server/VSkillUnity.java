package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.server.maps.MapleMap;
import org.gms.util.Randomizer;

import java.awt.Point;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/** 神圣团结。队友只允许一名施法者占用，释放时不能误删下一次施放的配对。 */
final class VSkillUnity {
    private static final ConcurrentHashMap<Character, VSkillUnity> PAIRS = new ConcurrentHashMap<>();

    private final Character owner;
    private final MapleMap map;
    private final LongSupplier clock;
    private final long end;
    private Character partner;

    VSkillUnity(Character owner, MapleMap map, LongSupplier clock, long end) {
        this.owner = owner;
        this.map = map;
        this.clock = clock;
        this.end = end;
    }

    private boolean expired() {
        return clock.getAsLong() >= end;
    }

    private Point position(Character ally) {
        if (ally == null || ally == owner || owner.getPartyId() <= 0 || ally.getPartyId() != owner.getPartyId()
                || !ally.isAlive() || !ally.isLoggedInWorld() || ally.isChangingMaps() || ally.getMap() != map
                || map.getCharacterById(ally.getId()) != ally) return null;
        Job job = ally.getJob();
        if (job == null || job.isA(Job.PAGE)) return null;
        Point origin = owner.getPosition();
        Point point = ally.getPosition();
        // 282 的配对判定取最后一组 lt2/rb2，不能用攻击框或半径 500 的圆。
        if (origin == null || point == null || Math.abs((long) point.x - origin.x) > 2500
                || Math.abs((long) point.y - origin.y) > 1500) return null;
        return new Point(point);
    }

    Point current() {
        Point point = partner != null && !expired() && PAIRS.get(partner) == this ? position(partner) : null;
        if (point == null) release();
        return point;
    }

    // 只在首次建立或换人时返回落点。重复检查不重播队友的特效。
    Point refresh() {
        if (current() != null || expired() || owner.getPartyId() <= 0) return null;
        var candidates = new ArrayList<>(owner.getPartyMembersOnSameMap());
        while (!candidates.isEmpty()) {
            Character ally = candidates.remove(Randomizer.nextInt(candidates.size()));
            Point point = position(ally);
            if (point == null) continue;
            // 等待清理的旧回调不能占用已到期的配对。这里只读取截止时刻，不进入别人的会话锁。
            var holder = PAIRS.compute(ally, (key, old) -> old == null || old.expired() ? this : old);
            if (holder == this) {
                partner = ally;
                return point;
            }
        }
        return null;
    }

    void release() {
        if (partner != null) PAIRS.remove(partner, this);
        partner = null;
    }
}
