package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.client.inventory.InventoryType;
import org.gms.constants.skills.NightWalker;
import org.gms.server.life.Element;
import org.gms.server.life.Monster;
import org.gms.server.maps.FieldLimit;
import org.gms.server.maps.Summon;
import org.gms.util.Randomizer;

import java.awt.Point;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ScheduledFuture;

/** 083 的黑暗精灵实例是开关载体。状态只在持有本次地图 Session 锁时读写。 */
final class ShadowBat {
    static final int SHADOW = 1, RAVENOUS = 2;
    static final int AFFINITY = 14120008;
    private static final int RANGE = 450;
    private static final int TRAVEL = 240, IMPACT = 120;
    private final VSkillExpansion.Session session;
    private final ArrayDeque<Bat> flock = new ArrayDeque<>();
    private final Set<Flight> pending = new HashSet<>();
    private Summon source;
    private int mode;
    private int throwsLanded;
    private int ravenousCount;

    private record Bat(long expires, boolean enhanced) {}

    ShadowBat(VSkillExpansion.Session session) {
        this.session = session;
    }

    static boolean nightWalker(Character owner) {
        var job = owner.getJob();
        return job == Job.NIGHTWALKER1 || job == Job.NIGHTWALKER2 || job == Job.NIGHTWALKER3 || job == Job.NIGHTWALKER4;
    }

    static boolean reserved(int id) {
        return switch (id) {
            case 14001027, 14000027, 14000028, 14000029, 14121016, 14120017, 14120018, 14120019, 14120020 -> true;
            default -> false;
        };
    }

    static boolean throwing(Character owner, int skill) {
        return switch (skill) {
            case NightWalker.LUCKY_SEVEN -> nightWalker(owner);
            case NightWalker.TRIPLE_THROW -> owner.getJob() == Job.NIGHTWALKER3 || owner.getJob() == Job.NIGHTWALKER4;
            case 14121001, 14121002 -> owner.getJob() == Job.NIGHTWALKER4;
            default -> false;
        } && owner.getSkillLevel(skill) > 0;
    }

    private void reset(Summon summon, int next) {
        for (var flight : pending) flight.task.cancel(false);
        pending.clear();
        source = summon;
        mode = next;
        throwsLanded = ravenousCount = 0;
        flock.clear();
    }

    void close() {
        reset(null, 0);
    }

    private boolean equipped() {
        var equipped = session.owner.getInventory(InventoryType.EQUIPPED);
        var claw = equipped == null ? null : equipped.getItem((short) -11);
        return claw != null && claw.getItemId() / 10000 == 147;
    }

    // -1 查询，0 停用，1 暗影，2 饥饿。同一召唤暂时换下拳套不会重置停用选择。
    int mode(int requested) {
        var owner = session.owner;
        var current = owner.getSummonByKey(NightWalker.DARKNESS);
        if (current == null || !nightWalker(owner) || !session.present() || !session.summoned(NightWalker.DARKNESS)
                || !owner.hasActiveBuff(NightWalker.DARKNESS) || current.getSkillLevel() < 1
                || owner.getSkillLevel(NightWalker.DARKNESS) < current.getSkillLevel()) {
            reset(null, 0);
            return -1;
        }
        if (source != current) reset(current, SHADOW);
        if (!equipped() || FieldLimit.SUMMON.check(session.map.getFieldLimit())) return -1;
        if (requested != -1) {
            if (requested < 0 || requested > RAVENOUS || requested == RAVENOUS && owner.getJob() != Job.NIGHTWALKER4) return -1;
            if (requested != mode) reset(current, requested);
        }
        return mode;
    }

    private boolean active() {
        return mode(-1) > 0 && !session.map.isTown() && session.ready()
                && (mode != RAVENOUS || session.owner.getJob() == Job.NIGHTWALKER4);
    }

    private boolean present(Monster target) {
        return VSkillTimeline.present(session.map, target);
    }

    // 两个入口传入的都是服务端实扣回执。致死结算可能先移除怪物，不能用当前地图反推是否命中。
    void throwStar(Map<Integer, Integer> hits) {
        if (!active() || hits.values().stream().noneMatch(lines -> lines > 0)) return;
        Monster survivor = hits.entrySet().stream().filter(hit -> hit.getValue() > 0)
                .map(hit -> session.map.getMonsterByOid(hit.getKey())).filter(this::present).findFirst().orElse(null);
        landedStar(new Point(session.owner.getPosition()), survivor);
    }

    void servant(int skill, Point anchor, List<Monster> landed) {
        if (landed.isEmpty() || !throwing(session.owner, skill) || !active()) return;
        landedStar(anchor, landed.stream().filter(this::present).findFirst().orElse(null));
    }

    private int affinity() {
        return session.owner.getJob() == Job.NIGHTWALKER4 ? Math.clamp(session.owner.getSkillLevel(AFFINITY), 0, 30) : 0;
    }

    private void landedStar(Point origin, Monster survivor) {
        long now = session.time();
        while (!flock.isEmpty() && now >= flock.getFirst().expires()) flock.removeFirst();
        int passive = affinity();
        boolean hungry = mode == RAVENOUS;
        // 没有存活的受击者时只积累。饥饿蝙蝠也不能借尸体转向旁边的首领。
        if (!flock.isEmpty() && present(survivor) && (hungry || Randomizer.nextInt(100) < (passive > 0 ? 80 : 50))) {
            Monster target = hungry ? nearby(origin, Set.of(), true) : survivor;
            if (present(target) && inRange(origin, target)) {
                boolean enhanced = flock.removeFirst().enhanced() && passive > 0;
                new Flight(enhanced, passive).launch(origin, target, false);
            }
        }
        // 多段、多目标和全部秒杀都只按一次成功投掷入账。
        if (++throwsLanded < 3) return;
        throwsLanded = 0;
        if (flock.size() >= (hungry ? 5 : passive > 0 ? 3 : 2)) return;
        boolean enhanced = hungry && passive > 0 && ++ravenousCount == 5;
        if (enhanced) ravenousCount = 0;
        flock.addLast(new Bat(now + 60_000, enhanced));
    }

    // 400041037 在各实扣目标原地放出普通蝙蝠，不消费已积存的蝙蝠，也不推进第五只强化。
    void bite(List<Monster> landed) {
        if (!active()) return;
        int passive = affinity();
        for (Monster target : landed) {
            if (present(target)) new Flight(false, passive).launch(new Point(target.getPosition()), target, true);
        }
    }

    private static boolean inRange(Point origin, Monster mob) {
        return origin.distanceSq(mob.getPosition()) <= RANGE * RANGE;
    }

    private Monster nearby(Point origin, Set<Integer> visited, boolean bossesFirst) {
        var order = Comparator.comparingLong((Monster m) -> bossesFirst && m.isBoss() ? -m.getMaxHp() : 0L)
                .thenComparingDouble(m -> origin.distanceSq(m.getPosition())).thenComparingInt(Monster::getObjectId);
        return session.map.getMonsters().stream().filter(Monster.class::isInstance).map(Monster.class::cast)
                .filter(m -> !visited.contains(m.getObjectId()) && present(m) && inRange(origin, m))
                .min(order).orElse(null);
    }

    // 同一只蝙蝠只保留下一跳。每跳先起飞，240ms 后实扣成功才发 120ms 命中表现。
    private final class Flight {
        private final Summon summoned = source;
        private final int selected = mode;
        private final int rank = Math.min(20, summoned.getSkillLevel());
        private final boolean hungry = selected == RAVENOUS;
        private final Set<Integer> visited = new HashSet<>();
        private final boolean enhanced;
        private final int passive;
        private ScheduledFuture<?> task;

        Flight(boolean enhanced, int passive) {
            this.enhanced = enhanced;
            this.passive = passive;
        }

        private boolean valid() {
            return active() && source == summoned && mode == selected && affinity() >= passive;
        }

        void launch(Point origin, Monster target, boolean local) {
            if (!valid() || !present(target) || !inRange(origin, target) || !visited.add(target.getObjectId())) return;
            int hop = visited.size();
            int id = hungry ? (local ? 14120020 : 14120018) : (local ? 14000029 : 14000028);
            Point from = new Point(origin);
            Point to = new Point(target.getPosition());
            VSkillTimeline.send(session, id, rank, 1, from, to.x < from.x, TRAVEL + IMPACT, List.of(to));
            task = TimerManager.getInstance().schedule(() -> {
                synchronized (session) {
                    // 取消后已在途的回调或上一跳重复执行，不得消耗下一跳的任务。
                    if (visited.size() != hop || !pending.remove(this)) return;
                    land(from, target, id, hop);
                }
            }, TRAVEL);
            pending.add(this);
        }

        private void land(Point origin, Monster target, int id, int hop) {
            if (!valid() || !present(target) || !inRange(origin, target)) return;
            int lines = enhanced ? 3 : hungry ? 2 : 1;
            int damage = enhanced ? 330 + 5 * passive : hungry ? 380 + 5 * rank
                    : 110 + 2 * rank + (passive == 0 ? 0 : 80 + 4 * passive);
            int rate = !hungry && !target.isBoss() ? damage * (passive == 0 ? 135 : 185) / 100 : damage;
            var impact = new VSkillImpact(id, rate, lines, 1, 0, 0, true, false, Element.DARKNESS,
                    ShadowBat.this::present, mob -> {});
            // 目标与免疫由共用结算再次核实。不能把目标仍存活设为结算后条件，否则致死命中会丢失。
            var owner = session.owner;
            var points = new VSkillHit(owner, session.map, rank).applySpecial(impact, origin, this::valid, target);
            if (points.isEmpty()) return;
            Point to = points.getFirst();
            VSkillTimeline.send(session, id, rank, 1, to, to.x < origin.x, IMPACT, points);
            if (hop == 1) owner.addHP(Math.max(1, owner.getCurrentMaxHp() / (enhanced ? 20 : 100)));
            var spear = session.active.get(VSkillRule.SPEAR);
            if (spear != null) spear.shadowSpear(target);
            if (!hungry && hop <= (passive > 0 ? 4 : 3)) launch(to, nearby(to, visited, false), true);
        }
    }
}
