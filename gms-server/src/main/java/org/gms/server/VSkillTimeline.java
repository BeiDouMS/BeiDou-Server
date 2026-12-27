package org.gms.server;

import org.gms.client.Character;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.OutPacket;
import org.gms.server.life.Monster;
import org.gms.server.maps.MapleMap;
import org.gms.util.PacketCreator;

import java.awt.Point;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.ScheduledFuture;
import java.util.function.IntConsumer;
import java.util.function.Predicate;

import static org.gms.server.VSkillRule.*;

/** 一次施放一条队列。冷却、重按、子形态和断线共享同一会话锁，旧回调不能命中新角色。 */
abstract class VSkillTimeline {
    private record Event(long when, long sequence, Runnable action) {}

    private final PriorityQueue<Event> queue = new PriorityQueue<>(Comparator.comparingLong(Event::when)
            .thenComparingLong(Event::sequence));
    private ScheduledFuture<?> task;
    private long token;
    private long order;
    private long scheduled = Long.MAX_VALUE;
    private boolean running;
    private boolean stopped;
    private final VSkillHit hit;

    final VSkillExpansion.Session session;
    final VSkillRule source;
    final Character owner;
    final MapleMap map;
    final StatEffect effect;
    final int level;
    final long start;
    final VSkillGauge gauge;
    final int trigger;
    VSkillRule rule;
    long end;
    long ready;
    int bonus;
    int strength;
    int count;
    int shield;
    int spent;
    boolean fixed;
    boolean left;
    Point anchor;
    Point destination;
    Monster focus;
    VSkillUnity unity;
    final Set<Integer> visited = new HashSet<>();
    final Map<Integer, Integer> stacks = new HashMap<>();
    final List<Monster> landed = new ArrayList<>();

    VSkillTimeline(VSkillExpansion.Session session, VSkillRule rule, int level, StatEffect effect, int trigger) {
        this.session = session;
        this.source = this.rule = rule;
        this.owner = session.owner;
        this.map = session.map;
        this.level = level;
        this.effect = effect;
        this.gauge = session.gauge;
        this.trigger = trigger;
        this.start = now();
        this.end = start + rule.duration(effect);
        this.anchor = here();
        this.left = owner.isFacingLeft();
        this.hit = new VSkillHit(owner, map, level);
    }

    final long now() {
        return session.time();
    }

    final boolean valid() {
        return !stopped && (session.active.get(source) == this || session.lingering.contains(this)) && session.present()
                && source.accepts(owner) && owner.getSkillLevel(source.id) >= level && now() < end;
    }

    final void stop() {
        if (stopped) return;
        stopped = true;
        if (unity != null) unity.release();
        reset();
        session.active.remove(source, this);
        session.updateBonus();
        if (source == JUPITER) {
            session.detach();
            long duration = effect.getCooldown() * 1000L - (30 - count) * 3400L - (now() - start);
            session.cooldown(JUPITER, duration, now());
        }
        if (!session.lingering.remove(this)) {
            map.broadcastMessage(owner, PacketCreator.skillCancel(owner, rule.id), true);
        }
    }

    final void reset() {
        token++;
        if (task != null) task.cancel(false);
        scheduled = Long.MAX_VALUE;
        queue.clear();
    }

    final void after(int delay, Runnable action) {
        at(now() + delay, action);
    }

    final void at(long when, Runnable action) {
        if (stopped || when >= end || queue.size() >= 128) return;
        queue.add(new Event(when, order++, action));
        arm();
    }

    final void series(int delay, int interval, int times, IntConsumer action) {
        if (times <= 0 || interval <= 0) return;
        long first = now() + delay;
        class Loop implements Runnable {
            private int previous = -1;
            public void run() {
                int index = (int) Math.max(previous + 1L, (now() - first) / interval);
                if (index >= times) return;
                previous = index;
                action.accept(index);
                long due = first + (index + 1L) * interval;
                if (index + 1 < times && valid()) after((int) Math.max(1L, due - now()), this);
            }
        }
        after(delay, new Loop());
    }

    final void arm() {
        if (running || stopped) return;
        long wake = queue.isEmpty() ? end : Math.min(queue.element().when, end);
        if (wake >= scheduled) return;
        long generation = ++token;
        if (task != null) task.cancel(false);
        scheduled = wake;
        task = TimerManager.getInstance().schedule(() -> tick(generation), Math.max(1, wake - now()));
    }

    private void tick(long generation) {
        synchronized (session) {
            if (generation != token || stopped) return;
            scheduled = Long.MAX_VALUE;
            running = true;
            try {
                if (!valid()) {
                    stop();
                    return;
                }
                long at = now();
                while (!queue.isEmpty() && queue.element().when <= at && valid()) {
                    queue.remove().action.run();
                }
                if (!valid()) stop();
            } catch (RuntimeException ex) {
                stop();
                throw ex;
            } finally {
                running = false;
                arm();
            }
        }
    }

    final void send(int phase, Point origin, List<Point> points) {
        if (!valid() || session.lingering.contains(this)) return;
        long visible = source == PUNISHER || source == WIND_SPIRIT ? start + source.duration(effect) : end;
        send(session, rule.id, level, phase, origin, left, visible - now(), points,
                rule == FLARE && phase == 0 && trigger == VSkillStance.MOON);
    }

    static void send(VSkillExpansion.Session session, int id, int level, int phase, Point origin,
                     boolean left, long remaining, List<Point> points) {
        send(session, id, level, phase, origin, left, remaining, points, false);
    }

    private static void send(VSkillExpansion.Session session, int id, int level, int phase, Point origin,
                             boolean left, long remaining, List<Point> points, boolean moon) {
        var packet = OutPacket.create(SendOpcode.SKILL_EFFECT);
        packet.writeInt(session.owner.getId());
        packet.writeInt(id);
        packet.writeByte(level);
        packet.writeByte(phase);
        packet.writeByte(4);
        packet.writeByte(left ? 1 : 0);
        packet.writePos(origin);
        packet.writeInt(Math.clamp(remaining, 1, Integer.MAX_VALUE));
        packet.writeByte(points.size());
        for (var target : points) packet.writePos(target);
        // 仅沉月起手补充素材编号，主技能号不变，结束和命中仍能找到同一条时间线。
        if (moon) packet.writeInt(400011049);
        session.map.broadcastMessage(session.owner, packet, true);
    }

    final Point here() {
        return new Point(owner.getPosition());
    }

    final Point ahead(Point point, int x, int y) {
        return new Point(point.x + (left ? -x : x), point.y + y);
    }

    final boolean present(Monster monster) {
        return present(map, monster);
    }

    static boolean present(MapleMap map, Monster monster) {
        return monster != null && monster.isAlive() && !monster.isFake() && monster.getPosition() != null
                && map.getMonsterByOid(monster.getObjectId()) == monster && !monster.getStats().isFriendly();
    }

    final List<Monster> nearby(Point center, int radius, int limit, Predicate<Monster> extra) {
        return map.getMonsters().stream().filter(Monster.class::isInstance).map(Monster.class::cast)
                .filter(m -> present(m) && center.distanceSq(m.getPosition()) <= (long) radius * radius && extra.test(m))
                .sorted(Comparator.comparingLong((Monster m) -> m.isBoss() ? -m.getMaxHp() : 0L)
                        .thenComparingDouble(m -> center.distanceSq(m.getPosition())).thenComparingInt(Monster::getObjectId))
                .limit(limit).toList();
    }

    final Monster nearest(Point center, int radius) {
        var found = nearby(center, radius, 1, mob -> true);
        return found.isEmpty() ? null : found.getFirst();
    }

    final Predicate<Monster> rect(Point center, int x1, int y1, int x2, int y2) {
        return mob -> {
            Point point = mob.getPosition();
            int x = (point.x - center.x) * (left ? 1 : -1);
            int y = point.y - center.y;
            return x >= x1 && x <= x2 && y >= y1 && y <= y2;
        };
    }

    final int damage() {
        return effect.getDamage();
    }

    final int lines() {
        return effect.getAttackCount();
    }

    final int targets() {
        return effect.getMobCount();
    }

    final boolean attack(int phase, Point center, int x1, int y1, int x2, int y2) {
        return strike(phase, center, damage(), lines(), targets(), rect(center, x1, y1, x2, y2));
    }

    final boolean strike(int phase, Point center, int percent, int lines, int targets, Predicate<Monster> allowed) {
        return strike(phase, center, percent, lines, targets, 0, 0, allowed);
    }

    final boolean strike(int phase, Point center, int percent, int lines, int targets, int crit, int ignore,
                         Predicate<Monster> allowed) {
        return !resolveStrike(phase, center, percent, lines, targets, crit, ignore, allowed, null).isEmpty();
    }

    // 下一跳从本次实际下发的命中坐标出发。死亡或击退后再读怪物坐标会偏移。
    final Point jump(int phase, Point origin, Monster target, int percent, int lines) {
        var points = resolveStrike(phase, origin, percent, lines, 1, 0, 0, this::present, target);
        return points.isEmpty() ? null : points.getFirst();
    }

    private List<Point> resolveStrike(int phase, Point center, int percent, int lines, int targets, int crit, int ignore,
                                      Predicate<Monster> allowed, Monster selected) {
        landed.clear();
        if (!valid() || center == null) return List.of();
        var impact = new VSkillImpact(rule.id, percent, lines, targets, crit, ignore,
                rule.ignoresReflection() || rule == EVISCERATE && fixed,
                rule.magic(), rule.element(), allowed, landed::add);
        var points = hit.applySpecial(impact, center, this::valid, selected);
        if (!points.isEmpty() || rule == SHARK || rule == GALE || rule == PEACEMAKER
                || rule == JUPITER || rule == THUNDER_BREAK || rule == QUIVER) {
            send(phase, center, points);
        }
        if (source == BREAK && !points.isEmpty() && valid()) VSkillCast.zodiacWave(owner, rule.id, 0);
        return points;
    }

    final void move(Point destination) {
        Point from = here();
        if (destination == null || from.equals(destination)) return;
        owner.markTeleportLikeMove(from, destination);
        map.movePlayer(owner, new Point(destination));
        send(4, from, List.of(destination));
    }

    // FootholdTree only accepts horizontal segments ordered from left to right.
    // Sample each short segment at foot height, including the uphill/downhill case.
    static boolean crossesWall(org.gms.server.maps.FootholdTree tree, Point a, Point b) {
        if (tree == null || a.x == b.x) return false;
        int y = Math.min(a.y, b.y) - 1;
        return tree.findWall(new Point(Math.min(a.x, b.x), y),
                new Point(Math.max(a.x, b.x), y)) != null;
    }

    final Point landing(int range) {
        Point result = null;
        Point from = here();
        // 沿地面逐步确认落点，遇墙或断层即停；不采用客户端报告的最终位置。
        for (int step = 30; step <= range; step += 30) {
            Point probe = ahead(from, step, (result == null ? 0 : result.y - from.y) - 35);
            Point ground = map.getPointBelow(probe);
            if (ground == null || ground.y - probe.y > 70 || Math.abs(ground.x - probe.x) > 5) break;
            if (crossesWall(map.getFootholds(), result == null ? from : result, ground)) break;
            result = ground;
        }
        return result;
    }
}
