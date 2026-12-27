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
import org.gms.server.life.MonsterHit;
import org.gms.server.maps.MapleMap;
import org.gms.service.VCoreEvents;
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
    private final int originRound;
    private final BooleanSupplier originLive;
    private final Map<Integer, Integer> hits = new HashMap<>();
    private final java.util.Set<Integer> pierced = new java.util.HashSet<>();
    private VSkillFlight flight;
    private java.util.Set<Integer> lastBombardment = java.util.Set.of();
    private boolean struckBoss;
    private int killedNormal;
    // 每次雷球有独立的 VSkillHit。按成功触电次数累计，漏击和周围电流均不计次。
    private int jupiterShocks;
    private final List<Monster> infected = new ArrayList<>();
    private Monster poisonTarget;

    List<Monster> infected() {
        return List.copyOf(infected);
    }

    void poisonTarget(Monster mob) {
        poisonTarget = mob;
    }

    void flight(VSkillFlight flight) {
        this.flight = flight;
    }

    boolean struckBoss() {
        return struckBoss;
    }

    int killedNormal() {
        return killedNormal;
    }

    VSkillHit(Character owner, MapleMap map, int level) {
        this(owner, map, level, -1, null);
    }

    VSkillHit(Character owner, MapleMap map, int level, int originRound, BooleanSupplier originLive) {
        this.owner = owner;
        this.map = map;
        this.level = level;
        this.originRound = originRound;
        this.originLive = originLive;
    }

    private boolean targetable(Monster mob, VSkillPattern pattern, Point origin, boolean left, int phase, boolean big) {
        if (!mob.isAlive() || mob.isFake() || mob.getStats().isFriendly() || mob.getPosition() == null) return false;
        int oid = mob.getObjectId();
        int limit = pattern.perMobLimit(phase == VSkillCast.STAGE);
        if (limit > 0 && hits.getOrDefault(oid, 0) >= limit) return false;
        if (flight == null || pattern == VSkillPattern.TORNADO && phase != VSkillCast.STAGE) {
            return pattern.contains(origin, mob.getPosition(), left, phase, big);
        }
        if (pattern == VSkillPattern.BOLT) return flight.boltTarget(oid, mob.getPosition());
        if (pattern == VSkillPattern.SPEAR) {
            if (pierced.contains(oid)) return true;
            if (flight.done() && phase == VSkillCast.EXTEND || pierced.size() >= 12) return false;
        }
        return flight.overlaps(mob.getPosition());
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
        struckBoss = false;
        killedNormal = 0;
        boolean end = phase == VSkillCast.FINISH;
        boolean omen = pattern == VSkillPattern.OMEN;
        int mobCount = omen && end ? 12 : effect.getMobCount();
        int bounds = pattern == VSkillPattern.TRIGGER && effect.getSourceId() == pattern.child()
                ? VSkillCast.EXTEND : phase;
        boolean explosion = pattern == VSkillPattern.CHAIN && phase == VSkillCast.STAGE;
        var stream = explosion ? java.util.stream.Stream.ofNullable(poisonTarget)
                : map.getMonsters().stream().filter(Monster.class::isInstance).map(Monster.class::cast);
        var targets = stream
                .filter(m -> targetable(m, pattern, origin, left, bounds, big))
                .filter(m -> pattern != VSkillPattern.POOL_MAKER
                        || map.getPointBelow(new Point(m.getPosition().x, m.getPosition().y - 1)) != null)
                .sorted(targetOrder(pattern, origin))
                .limit(mobCount).toList();
        return resolve(pattern, effect, phase, big, embers, valid, targets, null);
    }

    /** 其余五转按服务器给出的范围过滤，命中、追伤和实际击杀走同一结算路径。 */
    List<Point> applySpecial(VSkillImpact impact, Point origin, BooleanSupplier valid) {
        return applySpecial(impact, origin, valid, null);
    }

    List<Point> applySpecial(VSkillImpact impact, Point origin, BooleanSupplier valid, Monster selected) {
        struckBoss = false;
        killedNormal = 0;
        if (!valid.getAsBoolean()) return List.of();
        var candidates = selected == null
                ? map.getMonsters().stream().filter(Monster.class::isInstance).map(Monster.class::cast)
                : List.of(selected).stream();
        var targets = candidates.filter(m -> m.isAlive() && !m.isFake() && !m.getStats().isFriendly() && m.getPosition() != null)
                .filter(impact.allowed())
                .sorted(targetOrder(null, origin)).limit(impact.targets()).toList();
        return resolve(null, null, VSkillCast.ATTACK, false, 0, valid, targets, impact);
    }

    private List<Point> resolve(VSkillPattern pattern, StatEffect effect, int phase, boolean big, int embers,
                                BooleanSupplier valid, List<Monster> targets, VSkillImpact impact) {
        if (targets.isEmpty()) return List.of();
        boolean special = impact != null;
        boolean end = phase == VSkillCast.FINISH;
        boolean omen = pattern == VSkillPattern.OMEN;
        boolean explosion = pattern == VSkillPattern.CHAIN && phase == VSkillCast.STAGE;
        int mobCount = special ? impact.targets() : effect.getMobCount();
        boolean magic = special ? impact.magic() : pattern.magic();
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
        var attribute = special ? ElementCode.fromElement(impact.element()) : switch (pattern) {
            case CROSS, DIVINE, ANGEL -> ElementCode.HOLY;
            case RAPID -> ElementCode.DARKNESS;
            case INFERNO, SALAMANDER, ORBITAL -> ElementCode.FIRE;
            case SNOW -> ElementCode.ICE;
            case CHAIN -> ElementCode.POISON;
            case ELEMENTAL -> switch (effect.getSourceId()) {
                case 400021013 -> ElementCode.FIRE;
                case 400021015 -> ElementCode.LIGHTNING;
                default -> ElementCode.NEUTRAL;
            };
            default -> ElementCode.NEUTRAL;
        };
        int rate = special ? impact.damage() : big ? 470 + 19 * level : omen && end ? 1570 + 62 * level : effect.getDamage();
        if (explosion) rate += Math.clamp(embers, 0, 5) * (30 + level);
        // 282 暗影投掷 common.u2 只加在连续段上，不再触发额外影枪，也不强化收尾。
        if (pattern == VSkillPattern.RAPID && phase == VSkillCast.ATTACK && VSkillExpansion.shadowSpearActive(owner)) {
            rate += 150 + 5 * level;
        }
        var landed = new LinkedHashMap<Integer, Integer>();
        var points = new ArrayList<Point>();
        int skillId = special ? impact.id() : effect.getSourceId();
        boolean shock = skillId == FrostStacks.JUPITER && mobCount == 1;
        var frost = FrostStacks.attack(owner, skillId, special ? impact.element() : attribute.toElement(),
                magic, targets.size() == 1, skillId != FrostStacks.JUPITER || shock && (jupiterShocks + 1) % 5 == 0);
        long total = 0;
        for (int i = 0; i < targets.size(); i++) {
            Monster mob = targets.get(i);
            int oid = mob.getObjectId();
            if (!valid.getAsBoolean()) break;
            if (!mob.isAlive() || map.getMonsterByOid(oid) != mob) continue;
            if (pattern == VSkillPattern.BOLT && !flight.boltTarget(oid, mob.getPosition())) continue;
            if (pattern == VSkillPattern.SPEAR && pierced.size() >= mobCount && !pierced.contains(oid)) continue;
            boolean canReflect = special ? !impact.noReflect() : !pattern.ignoresReflection(end || phase == VSkillCast.STAGE);
            if ((!special || !impact.ignoresImmunity()) && pattern != VSkillPattern.MAHA && !(end && pattern == VSkillPattern.CYCLONE)
                    && mob.isBuffed(magic ? MonsterStatus.MAGIC_IMMUNITY : MonsterStatus.WEAPON_IMMUNITY)) {
                // 083 反伤同时赋予相应免疫。免疫阻断主伤，不应让非豁免技能跳过反伤。
                if (canReflect) reflect(mob, magic);
                continue;
            }
            int lines = special ? impact.lines() : effect.getAttackCount();
            if (pattern == VSkillPattern.FIXED_SOUL) lines = 6; // summon.attack1.info 覆盖 common
            if (omen) {
                // 每个目标六枚，另外七枚轮流分配，不随敌人数放大。
                lines = end ? 12 : 6 + 7 / targets.size() + (i < 7 % targets.size() ? 1 : 0);
            }
            double amount = damage(pattern, mob, profile, base, rate, omen && !end, magic, impact);
            if (amount <= 0) continue;
            if (pattern == VSkillPattern.SALAMANDER) amount *= 1 + embers / 100.0;
            boolean holy = special ? impact.element() == Element.HOLY : pattern == VSkillPattern.CROSS || pattern == VSkillPattern.DIVINE;
            amount *= VSkillAuras.skillMultiplier(owner, mob, special ? impact.element()
                    : holy ? Element.HOLY : attribute.toElement(), magic, special ? impact.id() : effect.getSourceId());
            var main = ElementalDamageResolver.resolve(snapshot, attribute, charge, 0,
                    code -> mob.getElementalEffectiveness(code.toElement()), config);
            amount *= main.getMainMult();
            Point point;
            MonsterHit mainHit;
            long[] values = new long[lines];
            try (var ice = frost.target(mob, map)) {
                amount *= ice.finalMultiplier();
                int crit = (special ? impact.crit() : pattern.crit()) + (profile == null ? 0 : profile.critRate);
                long damage = 0;
                int criticalBits = 0;
                for (int line = 0; line < lines; line++) {
                    boolean critical = crit >= 100 || (crit > 0 && Randomizer.nextInt(100) < crit);
                    if (originRound >= 0 && critical) criticalBits |= 1 << line;
                    long raw = Math.round(critical ? amount * (DamageCalculator.critMultiplier(profile) + ice.extraCrit()) : amount);
                    values[line] = Math.min(cap, DamageLinesConfig.clampDamage(Math.max(1L, raw)));
                    damage = Math.min(Long.MAX_VALUE - damage, values[line]) + damage;
                }
                point = new Point(mob.getPosition());
                if (!valid.getAsBoolean() || !mob.isAlive()) continue;
                final int criticalMask = criticalBits;
                mainHit = map.hitMonsterWithFeedback(owner, mob, damage, applied -> {
                    if (originRound >= 0) {
                        if (applied > 0) map.broadcastMessage(HeroOrigin.feedback(oid, owner.getDamageSkin(), owner.getId(),
                                main.getMainElemCode(), main.getMainTag(), originRound, values, applied, criticalMask));
                        return;
                    }
                    // 保持分段顺序和皮肤，末段只显示剩余实扣，抢杀失败不冒数字。
                    long remaining = applied;
                    for (long line : values) {
                        long shown = Math.min(line, remaining);
                        if (shown <= 0) break;
                        map.broadcastMessage(PacketCreator.skillHit(oid, shown, owner.getDamageSkin(), owner.getId(),
                                main.getMainElemCode(), main.getMainTag()));
                        remaining -= shown;
                    }
                });
                if (mainHit.damage() == 0) continue;
                if (shock) jupiterShocks++;
                if (!mainHit.killed() && valid.getAsBoolean()) ice.landed();
            }
            boolean killed = mainHit.killed();
            total += Math.min(mainHit.damage(), Long.MAX_VALUE - total);
            if (!valid.getAsBoolean()) break;
            if (!killed && snapshot.getActiveElem() != 0 && mob.isAlive() && map.getMonsterByOid(oid) == mob) {
                var extra = ElementalSettledDamage.resolve(snapshot, attribute, charge, mainHit,
                        code -> mob.getElementalEffectiveness(code.toElement()), config);
                long bonus = Math.min(cap, DamageLinesConfig.clampDamage(extra.getBonusDamage()));
                if (bonus > 0 && mob.isAlive() && valid.getAsBoolean()) {
                    MonsterHit bonusHit = map.hitMonsterWithFeedback(owner, mob, bonus, applied ->
                            map.broadcastMessage(PacketCreator.elementBonusDamage(owner.getId(), oid,
                                    extra.getActiveElemCode(), extra.getBonusTag(), applied,
                                    (byte) (extra.isSameOrigin() ? 1 : 0), owner.getDamageSkin(), true)));
                    total += Math.min(bonusHit.damage(), Long.MAX_VALUE - total);
                    killed = bonusHit.killed();
                }
            }
            if (!valid.getAsBoolean()) break;
            points.add(point);
            landed.put(oid, originRound >= 0 ? HeroOrigin.lineCount(values, mainHit.damage()) : lines);
            if (pattern == VSkillPattern.ANGEL) VSkillAuras.mark(owner, mob);
            if (!special && pattern.perMobLimit(phase == VSkillCast.STAGE) > 0) hits.merge(oid, 1, Integer::sum);
            if (pattern == VSkillPattern.SPEAR) pierced.add(oid);
            if (pattern == VSkillPattern.BOLT) flight.boltLanded(oid);
            if (pattern == VSkillPattern.CHAIN && !explosion) infected.add(mob);
            if (mob.isBoss()) struckBoss = true;
            else if (killed) killedNormal++;
            if (special) impact.landed().accept(mob);
            if (canReflect) reflect(mob, magic);
        }
        if (pattern == VSkillPattern.POOL_MAKER) lastBombardment = java.util.Set.copyOf(landed.keySet());
        if (!landed.isEmpty() && valid.getAsBoolean()) {
            if (pattern == VSkillPattern.CYCLONE) {
                owner.addHP(owner.getCurrentMaxHp() / (end ? 10 : 100));
            }
            owner.dptOnDamage(special ? impact.id() : effect.getSourceId(), total);
            VCoreEvents.attack(owner, landed);
            if (pattern == VSkillPattern.RAPID && end) VSkillExpansion.rapidFinish(owner, landed);
            else if (pattern == VSkillPattern.RAPID) VSkillExpansion.rapidThrow(owner, landed);
            if (pattern == VSkillPattern.MAHA || special && impact.id() == VSkillRule.TIGER.id) {
                VSkillExpansion.blizzardHit(owner, map, skillId, landed);
            }
            if (pattern == VSkillPattern.SONIC || pattern == VSkillPattern.SOUL || pattern == VSkillPattern.FIXED_SOUL) {
                VSkillExpansion.linked(owner, pattern.id, landed);
            }
        } else if (originLive != null && total > 0 && originLive.getAsBoolean()) {
            // 已经实扣，但广播时越过动作终点。仅在同一次施放、同一会话和地图内补记一次统计。
            owner.dptOnDamage(impact.id(), total);
        }
        return points;
    }

    private Comparator<Monster> targetOrder(VSkillPattern pattern, Point origin) {
        var nearest = Comparator.comparingDouble((Monster m) -> origin.distanceSq(m.getPosition()))
                .thenComparingInt(Monster::getObjectId);
        if (pattern == VSkillPattern.ICBM || pattern == VSkillPattern.POOL_MAKER) {
            return Comparator.comparingLong((Monster m) -> m.isBoss() ? -m.getMaxHp() : 0L)
                    .thenComparingInt(m -> lastBombardment.contains(m.getObjectId()) ? 0 : 1)
                    .thenComparing(nearest);
        }
        if (pattern != VSkillPattern.SALAMANDER && pattern != VSkillPattern.ANGEL) return nearest;
        return Comparator.comparingLong((Monster m) -> m.isBoss() ? -m.getMaxHp() : 0L).thenComparing(nearest);
    }

    private double damage(VSkillPattern pattern, Monster mob, CombatStatProfile profile,
                                 int base, int skillRate, boolean omen, boolean magic, VSkillImpact impact) {
        var stats = mob.getStats();
        int rate = magic ? stats.getMdr() : stats.getPdr();
        int ignore = impact != null ? impact.ignore() : pattern.ignoreDefense() + CannonBurst.ignoreDefense(pattern, level);
        if (!magic) ignore += VSkillExpansion.markIgnore(owner, mob);
        double amount = base * (skillRate / 100.0);
        if (profile != null) {
            ignore += magic ? profile.ignoreMDR : profile.ignorePDR;
            amount *= profile.attackPercentMultiplier(magic) * profile.damagePercentMultiplier(stats)
                    * profile.finalDamageMultiplier;
        }
        if (impact == null && pattern.cannonBurst() && mob.isBoss()) amount *= 1 + CannonBurst.bossDamage(pattern, level) / 100.0;
        if (originRound >= 0 && mob.isBoss()) amount *= 1 + HeroOrigin.bossDamage(level) / 100.0;
        if (pattern == VSkillPattern.MAHA && mob.isBoss()) amount *= 1.2;
        if (omen && mob.isBoss()) amount *= 1.3; // common.bdR
        if (rate > 0) return amount * DefenseCalculator.defenseMultiplier(rate, ignore);
        int defense = magic ? stats.getMDDamage() : stats.getPDDamage();
        return Math.max(1, amount - Math.max(0, defense) * Math.max(0, 100 - ignore) / 100.0);
    }

    private void reflect(Monster mob, boolean magic) {
        MonsterStatus status = magic ? MonsterStatus.MAGIC_REFLECT : MonsterStatus.WEAPON_REFLECT;
        if (!mob.isBuffed(status)) return;
        var active = mob.getStati(status);
        var counter = active == null ? null : active.getMobSkill();
        var single = magic ? MobSkillType.MAGIC_COUNTER : MobSkillType.PHYSICAL_COUNTER;
        if (counter == null) {
            for (var skill : mob.getSkills()) {
                if (skill.type() != MobSkillType.PHYSICAL_AND_MAGIC_COUNTER && skill.type() != single) continue;
                counter = MobSkillFactory.getMobSkillOrThrow(skill.type(), skill.level());
                break;
            }
        }
        if (counter == null || counter.getType() != single
                && counter.getType() != MobSkillType.PHYSICAL_AND_MAGIC_COUNTER) return;
        int reflected = magic && counter.getType() != single ? counter.getY() : counter.getX();
        if (reflected > 0 && owner.isAlive() && owner.getMap() == map) {
            owner.addHP(-reflected);
            map.broadcastMessage(owner, PacketCreator.damagePlayer(0, mob.getId(), owner.getId(), reflected,
                    0, 0, false, 0, true, mob.getObjectId(), 0, 0), true);
        }
    }
}
