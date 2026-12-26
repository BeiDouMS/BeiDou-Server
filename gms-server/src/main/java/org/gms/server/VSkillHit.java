package org.gms.server;

import org.gms.client.Character;
import org.gms.server.life.Element;
import org.gms.combat.element.ElementCode;
import org.gms.combat.element.ElementalSettledDamage;
import org.gms.combat.element.ElementalConfig;
import org.gms.combat.element.ElementalDamageResolver;
import org.gms.combat.element.ElementalEnchantService;
import org.gms.combat.element.ElementalSnapshot;
import org.gms.client.status.MonsterStatus;
import org.gms.combat.damage.DamageCalculator;
import org.gms.combat.damage.DefenseCalculator;
import org.gms.combat.stat.CombatStatProfile;
import org.gms.config.DamageLinesConfig;
import org.gms.server.life.MobSkillFactory;
import org.gms.server.life.MobSkillType;
import org.gms.server.life.Monster;
import org.gms.server.maps.MapleMap;
import org.gms.service.VCoreSpecial;
import org.gms.util.PacketCreator;
import org.gms.util.Randomizer;

import java.awt.Point;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** 只接受服务端定时事件，不使用客户端传入的目标、坐标、伤害或等级。 */
final class VSkillHit {
    private final Character owner;
    private final MapleMap map;
    private final int level;
    private final Map<Integer, Integer> barrageHits = new HashMap<>();

    VSkillHit(Character owner, MapleMap map, int level) {
        this.owner = owner;
        this.map = map;
        this.level = level;
    }

    private boolean targetable(Monster mob, VSkillPattern pattern, Point origin, boolean left, int phase, boolean big) {
        return mob.isAlive() && !mob.isFake() && !mob.getStats().isFriendly() && mob.getPosition() != null
                && pattern.contains(origin, mob.getPosition(), left, phase, big)
                && (pattern != VSkillPattern.BARRAGE || barrageHits.getOrDefault(mob.getObjectId(), 0) < 20);
    }

    boolean hasTarget(VSkillPattern pattern, Point origin, boolean left) {
        return map.getMonsters().stream().anyMatch(m -> m instanceof Monster mob
                && targetable(mob, pattern, origin, left, VSkillCast.ATTACK, false));
    }

    /**
     * 一次脉冲按最近的目标选取，保持同距离时顺序稳定。按段封顶，按怪物提交一次总伤，
     * 与普通攻击相同，免得同一击的多个段反复触发地图死亡、掉落和受击回调。
     */
    List<Point> apply(VSkillPattern pattern, StatEffect effect, int phase, Point origin, boolean left, boolean big,
                      int embers, BooleanSupplier valid) {
        boolean end = phase == VSkillCast.FINISH;
        boolean omen = pattern == VSkillPattern.OMEN;
        int mobCount = omen && end ? 12 : effect.getMobCount();
        int bounds = pattern == VSkillPattern.TRIGGER && effect.getSourceId() == pattern.child()
                ? VSkillCast.EXTEND : phase;
        var targets = map.getMonsters().stream().filter(Monster.class::isInstance).map(Monster.class::cast)
                .filter(m -> targetable(m, pattern, origin, left, bounds, big))
                .sorted(targetOrder(pattern, origin))
                .limit(mobCount).toList();
        if (targets.isEmpty()) return List.of();

        boolean magic = pattern.magic();
        int base = magic ? owner.calculateMaxBaseMagicDamage(owner.getTotalMagic())
                : owner.calculateMaxBaseDamage(owner.getTotalWatk());
        long cap = owner.computeEffectiveDamageCap();
        if (base <= 0 || cap <= 0) return List.of();
        CombatStatProfile profile = owner.getCombatStatProfile();
        // 客户端没有计算这类服务器攻击。每个脉冲只读一次左轮，按目标计算原生克制。
        var service = ElementalEnchantService.getInstance();
        var config = service == null ? ElementalConfig.defaults() : ElementalConfig.load();
        var snapshot = service == null ? ElementalSnapshot.EMPTY : service.getSnapshot(owner);
        var charge = ElementalEnchantService.wkChargeElement(owner);
        var attribute = switch (pattern) {
            case CROSS, DIVINE, ANGEL -> ElementCode.HOLY;
            case RAPID -> ElementCode.DARKNESS;
            case INFERNO, SALAMANDER -> ElementCode.FIRE;
            case SNOW -> ElementCode.ICE;
            default -> ElementCode.NEUTRAL;
        };
        int rate = big ? 470 + 19 * level : omen && end ? 1570 + 62 * level : effect.getDamage();
        var landed = new LinkedHashMap<Integer, Integer>();
        var points = new ArrayList<Point>();
        long total = 0;
        for (int i = 0; i < targets.size(); i++) {
            Monster mob = targets.get(i);
            int oid = mob.getObjectId();
            if (!valid.getAsBoolean()) break;
            if (!mob.isAlive() || map.getMonsterByOid(oid) != mob) continue;
            if (!(end && pattern == VSkillPattern.CYCLONE)
                    && mob.isBuffed(magic ? MonsterStatus.MAGIC_IMMUNITY : MonsterStatus.WEAPON_IMMUNITY)) continue;
            int lines = effect.getAttackCount();
            if (pattern == VSkillPattern.FIXED_SOUL) lines = 6; // summon.attack1.info 覆盖 common
            if (omen) {
                // 每个目标六枚，另外七枚轮流分配，不随敌人数放大。
                lines = end ? 12 : 6 + 7 / targets.size() + (i < 7 % targets.size() ? 1 : 0);
            }
            double amount = damage(pattern, mob, profile, base, rate, omen && !end);
            if (amount <= 0) continue;
            if (pattern == VSkillPattern.SALAMANDER) amount *= 1 + embers / 100.0;
            var holy = pattern == VSkillPattern.CROSS || pattern == VSkillPattern.DIVINE;
            amount *= VSkillAuras.multiplier(owner, mob, holy ? Element.HOLY : Element.NEUTRAL, magic);
            var main = ElementalDamageResolver.resolve(snapshot, attribute, charge, 0,
                    code -> mob.getElementalEffectiveness(code.toElement()), config);
            amount *= main.getMainMult();
            int crit = pattern.crit() + (profile == null ? 0 : profile.critRate);
            long damage = 0;
            long[] values = new long[lines];
            for (int line = 0; line < lines; line++) {
                boolean critical = crit >= 100 || (crit > 0 && Randomizer.nextInt(100) < crit);
                long raw = Math.round(critical ? amount * DamageCalculator.critMultiplier(profile) : amount);
                values[line] = Math.min(cap, DamageLinesConfig.clampDamage(Math.max(1L, raw)));
                damage = Math.min(Long.MAX_VALUE - damage, values[line]) + damage;
            }
            Point point = new Point(mob.getPosition());
            long before = mob.getHp();
            if (!valid.getAsBoolean() || before <= 0) continue;
            for (long line : values) {
                map.broadcastMessage(PacketCreator.damageMonster(oid, line, owner.getDamageSkin()));
            }
            if (!map.damageMonster(owner, mob, damage) || mob.getHp() >= before) continue;
            if (!valid.getAsBoolean()) break;
            long dealt = Math.min(before - mob.getHp(), damage);
            total += Math.min(dealt, Long.MAX_VALUE - total);
            if (snapshot.getActiveElem() != 0 && mob.isAlive() && map.getMonsterByOid(oid) == mob) {
                var extra = ElementalSettledDamage.resolve(snapshot, attribute, charge, dealt,
                        code -> mob.getElementalEffectiveness(code.toElement()), config);
                long bonus = Math.min(cap, DamageLinesConfig.clampDamage(extra.getBonusDamage()));
                long remain = mob.getHp();
                if (bonus > 0 && remain > 0 && valid.getAsBoolean()) {
                    map.broadcastMessage(PacketCreator.elementBonusDamage(owner.getId(), oid, extra.getActiveElemCode(),
                            extra.getBonusTag(), bonus, (byte) (extra.isSameOrigin() ? 1 : 0)));
                    if (map.damageMonster(owner, mob, bonus) && mob.getHp() < remain) {
                        total += Math.min(Math.min(remain - mob.getHp(), bonus), Long.MAX_VALUE - total);
                    }
                }
            }
            points.add(point);
            landed.put(oid, lines);
            if (pattern == VSkillPattern.ANGEL) VSkillAuras.mark(owner, mob);
            if (pattern == VSkillPattern.BARRAGE) barrageHits.merge(oid, 1, Integer::sum);
            if (!pattern.ignoresReflection(end)) reflect(mob, magic);
        }
        if (!landed.isEmpty() && valid.getAsBoolean()) {
            if (pattern == VSkillPattern.CYCLONE) {
                owner.addHP(owner.getCurrentMaxHp() / (end ? 10 : 100));
            }
            owner.dptOnDamage(effect.getSourceId(), total);
            VCoreSpecial.attack(owner, landed);
        }
        return points;
    }

    private static Comparator<Monster> targetOrder(VSkillPattern pattern, Point origin) {
        var nearest = Comparator.comparingDouble((Monster m) -> origin.distanceSq(m.getPosition()))
                .thenComparingInt(Monster::getObjectId);
        if (pattern != VSkillPattern.SALAMANDER && pattern != VSkillPattern.ANGEL) return nearest;
        return Comparator.comparingInt((Monster m) -> m.isBoss() ? -m.getMaxHp() : 0).thenComparing(nearest);
    }

    private static double damage(VSkillPattern pattern, Monster mob, CombatStatProfile profile,
                                 int base, int skillRate, boolean omen) {
        boolean magic = pattern.magic();
        var stats = mob.getStats();
        int rate = magic ? stats.getMdr() : stats.getPdr();
        int ignore = pattern.ignoreDefense();
        double amount = base * (skillRate / 100.0);
        if (profile != null) {
            ignore += magic ? profile.ignoreMDR : profile.ignorePDR;
            amount *= profile.attackPercentMultiplier(magic) * profile.damagePercentMultiplier(stats)
                    * profile.finalDamageMultiplier;
        }
        if (omen && mob.isBoss()) amount *= 1.3; // common.bdR
        if (rate > 0) return amount * DefenseCalculator.defenseMultiplier(rate, ignore);
        int defense = magic ? stats.getMDDamage() : stats.getPDDamage();
        return Math.max(1, amount - Math.max(0, defense) * Math.max(0, 100 - ignore) / 100.0);
    }

    private void reflect(Monster mob, boolean magic) {
        if (!mob.isBuffed(magic ? MonsterStatus.MAGIC_REFLECT : MonsterStatus.WEAPON_REFLECT)) return;
        for (var skill : mob.getSkills()) {
            if (skill.type() != MobSkillType.PHYSICAL_AND_MAGIC_COUNTER) continue;
            var counter = MobSkillFactory.getMobSkillOrThrow(skill.type(), skill.level());
            int reflected = magic ? counter.getY() : counter.getX();
            if (reflected > 0) {
                owner.addHP(-reflected);
                map.broadcastMessage(owner, PacketCreator.damagePlayer(0, mob.getId(), owner.getId(), reflected,
                        0, 0, false, 0, true, mob.getObjectId(), 0, 0), true);
            }
            break;
        }
    }
}
