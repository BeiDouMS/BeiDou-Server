package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.client.SkillFactory;
import org.gms.client.inventory.InventoryType;
import org.gms.constants.skills.NightWalker;
import org.gms.server.life.Element;
import org.gms.server.life.Monster;
import org.gms.server.maps.FieldLimit;
import org.gms.server.maps.Summon;
import org.gms.util.PacketCreator;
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
    private static final int RANGE = 450, CHAIN_RANGE = 350;
    private static final int ENHANCED = 14110034, BOUNCE = 14110035, EXPLOSION = 14111036, BLOOD = 14120019;
    private static final int TRAVEL = 240, IMPACT = 120;
    private final VSkillExpansion.Session session;
    private final ArrayDeque<Bat> flock = new ArrayDeque<>();
    private final Set<Flight> pending = new HashSet<>();
    private Summon source;
    private int mode;
    private int throwsLanded;
    private int summonedCount;
    private int confirmed;
    private ScheduledFuture<?> watcher;
    final ShadowMark marks;

    private record Bat(long expires, boolean enhanced) {}

    ShadowBat(VSkillExpansion.Session session) {
        this.session = session;
        this.marks = new ShadowMark(session);
    }

    static boolean nightWalker(Character owner) {
        var job = owner.getJob();
        return job == Job.NIGHTWALKER1 || job == Job.NIGHTWALKER2 || job == Job.NIGHTWALKER3 || job == Job.NIGHTWALKER4;
    }

    static boolean reserved(int id) {
        return switch (id) {
            case 14001027, 14000027, 14000028, 14000029, 14110033, ENHANCED, BOUNCE, EXPLOSION,
                    14121016, 14120017, 14120018, BLOOD, 14120020,
                    ShadowMark.ELEMENT, 14100026, 14100027, 14110028, 14110029, 14120007, AFFINITY -> true;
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
        throwsLanded = summonedCount = 0;
        if (summon == null && watcher != null) {
            watcher.cancel(false);
            watcher = null;
        }
        flock.clear();
    }

    void close() {
        reset(null, 0);
        marks.close();
        confirm(0, false);
    }

    // 本人回执无坐标尾段。禁止使用广播，以免旁观者的互斥开关被改写。
    private void confirm(int value, boolean force) {
        if (!force && confirmed == value) return;
        confirmed = value;
        if (session.owner.isLoggedInWorld()) {
            session.owner.sendPacket(PacketCreator.skillEffect(session.owner, 14001027, value, (byte) 0x42, 4, (byte) 0));
        }
    }

    int select(int requested) {
        int result = mode(requested);
        confirm(Math.max(0, result < 0 ? mode(-1) : result), true);
        return result;
    }

    boolean toggle(int desired) {
        int current = mode(-1);
        if (current < 0 || (desired != SHADOW && desired != RAVENOUS)) {
            confirm(Math.max(0, current), true);
            return false;
        }
        return select(current == desired ? 0 : desired) >= 0;
    }

    private void refresh() {
        synchronized (session) {
            if (source != null) confirm(Math.max(0, mode(-1)), false);
        }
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
        if (source != current || mode == RAVENOUS && owner.getJob() != Job.NIGHTWALKER4) reset(current, SHADOW);
        if (watcher == null) watcher = TimerManager.getInstance().register(this::refresh, 1000, 1000);
        if (!equipped() || FieldLimit.SUMMON.check(session.map.getFieldLimit())) return -1;
        if (requested != -1) {
            if (requested < 0 || requested > RAVENOUS || requested == RAVENOUS && owner.getJob() != Job.NIGHTWALKER4) return -1;
            if (requested > 0 && requested != mode && !session.ready()) return -1;
            if (requested != mode) reset(current, requested);
        }
        return mode;
    }

    private boolean active() {
        int current = mode(-1);
        confirm(Math.max(0, current), false);
        return current > 0 && !session.map.isTown() && session.ready()
                && (mode != RAVENOUS || session.owner.getJob() == Job.NIGHTWALKER4);
    }

    private boolean present(Monster target) {
        return VSkillTimeline.present(session.map, target);
    }

    // 两个入口传入的都是服务端实扣回执。致死结算可能先移除怪物，不能用当前地图反推是否命中。
    void throwStar(Map<Integer, Integer> hits) {
        if (hits.values().stream().noneMatch(lines -> lines > 0) || !canMark()) return;
        var survivors = hits.entrySet().stream().filter(hit -> hit.getValue() > 0)
                .map(hit -> session.map.getMonsterByOid(hit.getKey())).filter(this::present).toList();
        landed(new Point(session.owner.getPosition()), survivors);
    }

    void servant(int skill, Point anchor, List<Monster> landed) {
        if (landed.isEmpty() || !throwing(session.owner, skill) || !canMark()) return;
        landed(anchor, landed.stream().filter(this::present).distinct().toList());
    }

    private boolean canMark() {
        return nightWalker(session.owner) && session.ready() && equipped() && !session.map.isTown();
    }

    private void landed(Point origin, List<Monster> survivors) {
        // 元素被动独立于蝙蝠开关。单次投掷先读取已有标记，再逐目标尝试加一层。
        if (active()) landedStar(origin, survivors.stream().max(Comparator.comparingInt(marks::stacks)).orElse(null));
        survivors.forEach(marks::proc);
    }

    // 仅在对应 282 模板缺失时，按同职业已学的 083 等级换算。补入模板后，零级仍为零。
    static int project(Character owner, int id, int legacy, int oldCap, int cap) {
        int nativeRank = owner.getSkillLevel(id);
        if (nativeRank > 0 || SkillFactory.getSkill(id) != null) return Math.clamp(nativeRank, 0, cap);
        return Math.ceilDiv(Math.clamp(owner.getSkillLevel(legacy), 0, oldCap) * cap, oldCap);
    }

    private record Affinity(int one, int two, int three) {
        int bonuses() { return Integer.signum(one) + Integer.signum(two) + Integer.signum(three); }
        int chance() { return 50 + (one > 0 ? 20 : 0) + (three > 0 ? 30 : 0); }
        int thirdDamage() { return three > 0 ? 80 + 4 * three : 0; }
        int damage(int rank) {
            return 110 + 2 * rank + (one > 0 ? 40 + 4 * one : 0) + (two > 0 ? 50 + 5 * two : 0) + thirdDamage();
        }
        int blast() { return 100 + 2 * two + (three > 0 ? 45 + three / 2 : 0); }
        int versus(Monster mob, int damage) { return mob.isBoss() ? damage : damage * (three > 0 ? 185 : 135) / 100; }
        boolean retains(Affinity used) { return one >= used.one && two >= used.two && three >= used.three; }
    }

    private Affinity affinity() {
        var owner = session.owner;
        var job = owner.getJob();
        return new Affinity(job == Job.NIGHTWALKER1 ? 0 : project(owner, 14100027, NightWalker.CLAW_MASTERY, 20, 20),
                job == Job.NIGHTWALKER3 || job == Job.NIGHTWALKER4
                        ? project(owner, 14110029, NightWalker.SHADOW_PARTNER, 30, 20) : 0,
                job == Job.NIGHTWALKER4 ? Math.clamp(owner.getSkillLevel(AFFINITY), 0, 30) : 0);
    }

    private void landedStar(Point origin, Monster survivor) {
        long now = session.time();
        while (!flock.isEmpty() && now >= flock.getFirst().expires()) flock.removeFirst();
        var passive = affinity();
        boolean hungry = mode == RAVENOUS;
        // 只让已有蝙蝠参与本击。标记增援一只，不能在本次递归起飞或越过召唤上限。
        if (!flock.isEmpty() && present(survivor)) {
            Monster target = hungry ? nearby(origin, Set.of(), true, RANGE) : survivor;
            int stacks = marks.stacks(target);
            int chance = passive.chance() * (stacks > 0 ? 2 : 1);
            boolean launch = hungry || flock.getFirst().enhanced() || chance >= 100 || Randomizer.nextInt(100) < chance;
            if (launch && present(target) && inRange(origin, target, RANGE)) {
                int count = Math.min(flock.size(), Math.max(1, stacks));
                for (int i = 0; i < count; i++) {
                    boolean enhanced = flock.removeFirst().enhanced() && (hungry ? passive.three() : passive.two()) > 0;
                    new Flight(enhanced, passive).launch(origin, target, false);
                }
                if (stacks > 0) summon(now, hungry, passive);
            }
        }
        if (++throwsLanded < 3) return;
        throwsLanded = 0;
        summon(now, hungry, passive);
    }

    private void summon(long now, boolean hungry, Affinity passive) {
        if (flock.size() >= (hungry ? 5 : 2 + passive.bonuses())) return;
        boolean enhanced = (hungry ? passive.three() : passive.two()) > 0 && ++summonedCount == 5;
        if (enhanced) summonedCount = 0;
        flock.addLast(new Bat(now + 60_000, enhanced));
    }

    // 400041037 在各实扣目标原地放出普通蝙蝠，不消费已积存的蝙蝠，也不推进第五只强化。
    void bite(List<Monster> landed) {
        if (!active()) return;
        var passive = affinity();
        for (Monster target : landed) {
            if (present(target)) new Flight(false, passive).launch(new Point(target.getPosition()), target, true);
        }
    }

    private static boolean inRange(Point origin, Monster mob, int range) {
        return origin.distanceSq(mob.getPosition()) <= range * range;
    }

    // 14110034/35 的 extraSkillInfo 指向 14111036，爆炸矩形不能复用 350 的弹跳半径。
    private static boolean inBlast(Point origin, Monster mob) {
        Point p = mob.getPosition();
        return Math.abs((long) origin.x - p.x) <= 120 && Math.abs((long) origin.y - p.y) <= 120;
    }

    private List<Monster> nearest(Point origin, Set<Integer> visited, boolean bossesFirst,
                                  java.util.function.Predicate<Monster> within, int count) {
        var order = Comparator.comparingLong((Monster m) -> bossesFirst && m.isBoss() ? -m.getMaxHp() : 0L)
                .thenComparingDouble(m -> origin.distanceSq(m.getPosition())).thenComparingInt(Monster::getObjectId);
        return session.map.getMonsters().stream().filter(Monster.class::isInstance).map(Monster.class::cast)
                .filter(m -> !visited.contains(m.getObjectId()) && present(m) && within.test(m))
                .sorted(order).limit(count).toList();
    }

    private Monster nearby(Point origin, Set<Integer> visited, boolean bossesFirst, int range) {
        var found = nearest(origin, visited, bossesFirst, mob -> inRange(origin, mob, range), 1);
        return found.isEmpty() ? null : found.getFirst();
    }

    // 同一只蝙蝠只保留下一跳。每跳先起飞，240ms 后实扣成功才发 120ms 命中表现。
    private final class Flight {
        private final Summon summoned = source;
        private final int selected = mode;
        private final int rank;
        private final boolean hungry = selected == RAVENOUS;
        private final Set<Integer> visited = new HashSet<>();
        private final boolean enhanced;
        private final Affinity passive;
        private final Set<Monster> blasted = new HashSet<>();
        private ScheduledFuture<?> task;

        Flight(boolean enhanced, Affinity passive) {
            this.enhanced = enhanced;
            this.passive = passive;
            this.rank = enhanced ? (hungry ? passive.three() : passive.two()) : Math.min(20, summoned.getSkillLevel());
        }

        private boolean valid() {
            return active() && source == summoned && mode == selected && affinity().retains(passive);
        }

        void launch(Point origin, Monster target, boolean local) {
            if (!valid() || !present(target) || !inRange(origin, target, visited.isEmpty() ? RANGE : CHAIN_RANGE) || !visited.add(target.getObjectId())) return;
            int hop = visited.size();
            int id = enhanced ? (hungry ? BLOOD : local ? BOUNCE : ENHANCED)
                    : hungry ? (local ? 14120020 : 14120018) : (local ? 14000029 : 14000028);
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
            if (!valid() || !present(target) || !inRange(origin, target, hop == 1 ? RANGE : CHAIN_RANGE)) return;
            int lines = hungry ? enhanced ? 3 : 2 : 1;
            int damage = hungry ? enhanced ? 330 + 5 * passive.three() : 380 + 5 * rank
                    : enhanced ? 320 + 5 * passive.two() + passive.thirdDamage() : passive.damage(rank);
            int rate = hungry ? damage : passive.versus(target, damage);
            var impact = new VSkillImpact(id, rate, lines, 1, 0, 0, true, false, Element.DARKNESS,
                    ShadowBat.this::present, mob -> {});
            // 目标与免疫由共用结算再次核实。不能把目标仍存活设为结算后条件，否则致死命中会丢失。
            var owner = session.owner;
            var points = new VSkillHit(owner, session.map, rank).applySpecial(impact, origin, this::valid, target);
            if (points.isEmpty() || !valid()) return;
            Point to = points.getFirst();
            VSkillTimeline.send(session, id, rank, 1, to, to.x < origin.x, IMPACT, points);
            if (hop == 1) owner.addHP(Math.max(1, owner.getCurrentMaxHp() / (enhanced && hungry ? 20 : 100)));
            var spear = session.active.get(VSkillRule.SPEAR);
            if (spear != null) spear.shadowSpear(target);
            if (hungry || !valid()) return;
            if (enhanced) explode(to);
            if (hop <= (enhanced ? 6 : 3 + passive.bonuses())) launch(to, nearby(to, visited, false, CHAIN_RANGE), true);
        }

        private void explode(Point origin) {
            // 同一只蝙蝠的多次爆炸只从第二次实扣同一目标起减半，免疫或被抢杀不计。
            var points = new java.util.ArrayList<Point>(3);
            for (var mob : nearest(origin, Set.of(), false, m -> inBlast(origin, m), 3)) {
                int rate = passive.versus(mob, passive.blast()) / (blasted.contains(mob) ? 2 : 1);
                var impact = new VSkillImpact(EXPLOSION, rate, 3, 1, 0, 0, true, false, Element.DARKNESS,
                        m -> present(m) && inBlast(origin, m), blasted::add);
                points.addAll(new VSkillHit(session.owner, session.map, rank).applySpecial(impact, origin, this::valid, mob));
                if (!valid()) return;
            }
            if (!points.isEmpty()) VSkillTimeline.send(session, EXPLOSION, rank, 1, origin, false, IMPACT, points);
        }
    }
}
