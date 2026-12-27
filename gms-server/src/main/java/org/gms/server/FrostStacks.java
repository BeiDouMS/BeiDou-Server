package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.status.MonsterStatus;
import org.gms.client.status.MonsterStatusEffect;
import org.gms.constants.skills.ILWizard;
import org.gms.server.life.Element;
import org.gms.server.life.Monster;
import org.gms.server.maps.MapleMap;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.LongSupplier;

/**
 * 282 IceLightning.applyFreezingCrushOnMob。冰层按角色实例和怪物实例隔离，
 * 不以可能复用的角色号或 OID 索引。一次魔法攻击对同一目标最多提交一次变动。
 */
public final class FrostStacks {
    private static final int CRUSH = 2200011;
    private static final int CLUTCH = 2220015;
    private static final int FURY = 2221054;
    private static final int SNOW = 400021067;
    static final int JUPITER = 400021094;
    private static final long DURATION = 20_000;
    private static final Map<Monster, Target> TARGETS = new WeakHashMap<>();
    private static final FrostStacks NONE = new FrostStacks(null, null, 0, false, 0, 0);

    private final Character owner;
    private final Skill slowSource;
    private final int crit;
    private final boolean lightning;
    private final int change;
    private final int maximum;

    private FrostStacks(Character owner, Skill slowSource, int crit, boolean lightning, int change, int maximum) {
        this.owner = owner;
        this.slowSource = slowSource;
        this.crit = crit;
        this.lightning = lightning;
        this.change = change;
        this.maximum = maximum;
    }

    public static FrostStacks attack(Character owner, int skill, Element element, boolean magic) {
        return attack(owner, skill, element, magic, false, true);
    }

    static FrostStacks attack(Character owner, int skill, Element element, boolean magic, boolean single, boolean consume) {
        if (!magic || skill <= 0) return NONE;
        Job job = owner.getJob();
        if (job != Job.IL_WIZARD && job != Job.IL_MAGE && job != Job.IL_ARCHMAGE) return NONE;
        // 083 没有 2200011 的独立学习入口。只将本职业实学的冰冻术映射为基础被动，
        // 不把核心加级、别的职业持有的技能、临时授权或已到期的技能当成学习记录。
        Skill coldBeam = null;
        boolean learned = false, enhanced = false, fury = false;
        var skills = owner.getEditableSkills();
        synchronized (skills) {
            for (var entry : skills.entrySet()) {
                var rank = entry.getValue();
                if (rank.skillLevel <= 0 || rank.expiration != -1) continue;
                switch (entry.getKey().getId()) {
                    case ILWizard.COLD_BEAM -> coldBeam = entry.getKey();
                    case CRUSH -> learned = true;
                    case CLUTCH -> enhanced = job == Job.IL_ARCHMAGE;
                    case FURY -> fury = job == Job.IL_ARCHMAGE;
                }
            }
        }
        if (!learned && coldBeam == null) return NONE;
        if (coldBeam == null) coldBeam = SkillFactory.getSkill(ILWizard.COLD_BEAM);
        boolean ice = element == Element.ICE;
        boolean lightning = element == Element.LIGHTING;
        boolean boost = ice && fury && owner.hasActiveBuff(FURY);
        int change = 0;
        if (ice) change = boost ? 5 : skill == SNOW && single ? 3 : 1;
        else if (lightning && consume && skill != 2211011 && skill != 2211015
                && skill != 2241007 && skill != 2241008) change = -1;
        return new FrostStacks(owner, coldBeam, enhanced ? 2 : 1, lightning, change, boost ? 8 : 5);
    }

    public Hit target(Monster mob, MapleMap map) {
        return target(mob, map, System.currentTimeMillis());
    }

    Hit target(Monster mob, MapleMap map, long now) {
        if (owner == null || !present(owner, map, mob)) return Hit.NONE;
        Target target;
        synchronized (TARGETS) {
            target = change > 0 ? TARGETS.computeIfAbsent(mob, ignored -> new Target()) : TARGETS.get(mob);
        }
        if (target == null) return Hit.NONE;
        synchronized (target) {
            Layer layer = target.layers(owner, now);
            int before = layer == null ? 0 : layer.count - layer.reserved;
            if (before == 0 && change <= 0) return Hit.NONE;
            // 普通攻击与 V 技可同时到达。先锁定一层供本次雷击独占，扣血时不持有目标锁。
            if (change < 0) layer.reserved++;
            return new Hit(target, this, mob, map, before, change < 0 ? layer : null);
        }
    }

    private static boolean present(Character owner, MapleMap map, Monster mob) {
        return map != null && owner.isAlive() && owner.getMap() == map && mob.isAlive()
                && map.getMonsterByOid(mob.getObjectId()) == mob;
    }

    /** 先取本击倍率，拿到实扣回执后才加层或消层。免疫、抢杀、换图、空打均不得记账。 */
    public static final class Hit implements AutoCloseable {
        private final Target target;
        private final FrostStacks rule;
        private final Monster mob;
        private final MapleMap map;
        private final int before;
        private final Layer reservation;
        private boolean finished;

        private Hit(Target target, FrostStacks rule, Monster mob, MapleMap map, int before, Layer reservation) {
            this.target = target;
            this.rule = rule;
            this.mob = mob;
            this.map = map;
            this.before = before;
            this.reservation = reservation;
        }

        public static final Hit NONE = new Hit(null, null, null, null, 0, null);

        public double finalMultiplier() {
            return before > 0 && rule.lightning ? 1 + before / 100.0 : 1;
        }

        public double extraCrit() {
            return before > 0 ? before * rule.crit / 100.0 : 0;
        }

        public void landed() {
            if (target != null) landed(System::currentTimeMillis);
        }

        void landed(long now) {
            landed(() -> now);
        }

        void landed(LongSupplier clock) {
            if (target == null || rule.change == 0) return;
            boolean valid = present(rule.owner, map, mob);
            synchronized (target) {
                if (finished) return;
                close();
                if (!valid) return;
                long now = clock.getAsLong();
                var current = target.layers(rule.owner, now);
                // 到期重建的层与先前预留的层无关。旧回调不能消费新状态。
                if (reservation != null && current != reservation) return;
                if (current == null) {
                    current = new Layer();
                    target.stacks.put(rule.owner, current);
                }
                current.count = rule.change > 0
                        ? Math.max(current.reserved, Math.min(rule.maximum, current.count + rule.change))
                        : current.count - 1;
                current.until = now + DURATION;
                if (current.count == 0) target.stacks.remove(rule.owner);
                target.publish(mob, rule.slowSource, now, clock, false);
            }
        }

        /** 未实扣或提前返回时释放预留，不刷新存续时间，也不广播。 */
        @Override public void close() {
            if (target == null) return;
            synchronized (target) {
                if (!finished && reservation != null) reservation.reserved--;
                finished = true;
            }
        }
    }

    private static final class Layer {
        int count;
        int reserved;
        long until;
    }

    private static final class Target {
        // 值不持有角色、地图或怪物，清图/换线后不会由静态表保活。
        private final Map<Character, Layer> stacks = new WeakHashMap<>();
        private MonsterStatusEffect slow;
        private long slowUntil;

        private Layer layers(Character owner, long now) {
            stacks.values().removeIf(layer -> now >= layer.until);
            return stacks.get(owner);
        }

        // 定时器可能迟到，或被其他技能打断。只允许当前冰层来源接续，不能夺回已转移的 SPEED。
        private synchronized void expire(Monster mob, MonsterStatusEffect expected, LongSupplier clock) {
            if (slow != expected || mob.getStati(MonsterStatus.SPEED) != expected) return;
            long now = clock.getAsLong();
            stacks.values().removeIf(layer -> now >= layer.until);
            publish(mob, expected.getSkill(), now, clock, true);
        }

        private void publish(Monster mob, Skill source, long now, LongSupplier clock, boolean expiry) {
            if (source == null) return;
            // 083 只有一个 SPEED 位。同一只怪上的冰层取最强减速，绝不合并两个角色的伤害加成。
            int strongest = 0;
            long end = 0;
            for (var layer : stacks.values()) {
                if (layer.count > strongest || layer.count == strongest && layer.until > end) {
                    strongest = layer.count;
                    end = layer.until;
                }
            }
            int speed = -15 * Math.min(strongest, 5);
            var previous = slow;
            if (!expiry) {
                var active = mob.getStati(MonsterStatus.SPEED);
                if (active == null) previous = null;
                // 较弱的后续命中不会重启强减速的计时器。强减速到期再按绝对截止时间接续。
                else if (active == previous && end == slowUntil
                        && active.getStati().getOrDefault(MonsterStatus.SPEED, 0) == speed) return;
            }
            var next = strongest == 0 ? null : new MonsterStatusEffect(
                    Map.of(MonsterStatus.SPEED, speed), source, null, false);
            boolean applied = mob.replaceFrostSlow(previous, next, end - now, () -> expire(mob, next, clock));
            slow = applied ? next : null;
            slowUntil = applied ? end : 0;
        }
    }
}
