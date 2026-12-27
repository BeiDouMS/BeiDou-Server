package org.gms.server;

import org.gms.client.BuffStat;
import org.gms.client.Character;
import org.gms.client.Disease;
import org.gms.client.Job;
import org.gms.client.SkillFactory;
import org.gms.client.VSkillUse;
import org.gms.client.ZeroTimeForce;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.constants.inventory.ItemConstants;
import org.gms.server.life.Element;
import org.gms.server.life.Monster;
import org.gms.server.maps.FieldLimit;
import org.gms.server.maps.MapleMap;
import org.gms.service.VCoreEvents;
import org.gms.util.PacketCreator;

import java.awt.Point;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

import static org.gms.server.VSkillRule.*;

/** 既有 VSkillCast 负责统一分派。客户端只提供方向、按键或准星，不提供伤害、怪物和资源数。 */
final class VSkillExpansion {
    private static final Map<Character, Session> SESSIONS = new ConcurrentHashMap<>();
    // 切图不补满锤子、风之气息及大海气息，角色对象释放后不再保留旧库存。
    private static final Map<Character, VSkillGauge> GAUGES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final LongSupplier CLOCK = () -> TimeUnit.NANOSECONDS.toMillis(System.nanoTime());

    private VSkillExpansion() {}

    static boolean handles(int id) {
        if (VSkillStance.handles(id) || ShadowBat.reserved(id)) return true;
        VSkillRule rule = VSkillRule.of(id);
        if (rule != null) return !rule.existing();
        return switch (id) {
            case 400011049, 400011074, 400011075, 400011076, 400011085, 400011132, 400011145,
                    400021029, 400021031, 400021040, 400021077, 400021112,
                    400031056, 400041062, 400041070, 400041071, 400041072, 400041073,
                    400041076, 400041077, 400041078, 400041079, 400051045,
                    400011040, 400011041, 400011042, 400011043, 400011044, 400011045, 400011046,
                    400011099, 400011100, 400011101, 400011102, 400011103, 400011135,
                    400030002, 400031010, 400031029, 400031054,
                    400041003, 400041004, 400041005, 400041026, 400011056, 400051003,
                    400011065, 400011122, 400011123, 400021043, 400021044, 400021045,
                    400031004, 400031021, 400031031, 400031068, 400041019, 400041027, 400041094,
                    400051013, 400051059, 400051060, 400051061, 400051062, 400051063, 400051064,
                    400051065, 400051066, 400051067, 400051101 -> true;
            default -> false;
        };
    }

    static void use(Character player, int id, long now, LongSupplier clock, int direction, Point aim) {
        VSkillRule rule = VSkillRule.of(id);
        boolean accepted = false;
        try {
            if (VSkillStance.handles(id)) {
                var session = SESSIONS.computeIfAbsent(player, owner -> new Session(owner, clock, now));
                synchronized (session) {
                    accepted = session.ready() && session.stance.use(id);
                }
                return;
            }
            if (rule == null || rule.existing() || rule.child() || rule.triggered()
                    || direction < -1 || direction > 1 || aim != null && rule != TRUE_SNIPE) return;
            var session = SESSIONS.computeIfAbsent(player, owner -> new Session(owner, clock, now));
            synchronized (session) {
                if (!session.ready()) return;
                VSkillSeries previous = session.active.get(rule);
                if (previous != null && previous.retireSearch()) previous = null;
                if (previous != null && (!previous.valid() || previous.passive && !player.skillIsCooling(id))) {
                    previous.stop();
                    previous = null;
                }
                if (previous != null) {
                    accepted = true;
                    previous.repeat(aim);
                    return;
                }
                if (aim != null) return;
                accepted = session.start(rule, direction, 0);
            }
        } finally {
            if (!accepted) player.sendPacket(PacketCreator.skillCancel(player, id));
            player.sendPacket(PacketCreator.enableActions());
        }
    }

    static void release(Character player, int id) {
        if (id != TRUE_SNIPE.id && !VSkillStance.handles(id)) return;
        var session = SESSIONS.get(player);
        if (session != null) synchronized (session) {
            if (VSkillStance.handles(id)) {
                session.stance.release(id);
                return;
            }
            var cast = session.active.get(TRUE_SNIPE);
            if (cast != null) cast.stop();
        }
    }

    static void leave(Character player) {
        Session session = SESSIONS.remove(player);
        if (session == null) return;
        synchronized (session) {
            session.bats.close();
            for (var cast : List.copyOf(session.active.values())) cast.stop();
            for (var cast : List.copyOf(session.lingering)) cast.stop();
            session.stance.close();
            session.gauge.wounds = 0;
            session.gauge.beyond = 0;
            session.gauge.protectedUntil = 0;
        }
    }

    static void ownerHit(Character player, int skill, Map<Integer, Integer> hits) {
        if (hits.isEmpty()) return;
        var session = SESSIONS.get(player);
        boolean throwing = ShadowBat.throwing(player, skill);
        if (session == null) {
            Job job = player.getJob();
            if (!throwing && job != Job.THUNDERBREAKER4 && job != Job.SHADOWER && job != Job.BLADE_MASTER
                    && job != Job.DAWNWARRIOR4 && job != Job.ARAN4 && job != Job.WINDARCHER4
                    && job != Job.NIGHTLORD && job != Job.BOWMASTER) return;
            session = SESSIONS.computeIfAbsent(player, owner -> new Session(owner, CLOCK, System.currentTimeMillis()));
        }
        synchronized (session) {
            if (!session.ready()) return;
            long now = session.time();
            if (throwing) session.bats.throwStar(hits);
            int first = hits.keySet().iterator().next();
            var target = session.map.getMonsterByOid(first);
            if (player.getJob() == Job.THUNDERBREAKER4 && !VSkillTimeline.present(session.map, target)) {
                // 多人集火时首只怪可能已消失，只能从本次确实打中的目标中补选。
                target = null;
                for (int oid : hits.keySet()) {
                    var candidate = session.map.getMonsterByOid(oid);
                    if (VSkillTimeline.present(session.map, candidate)) {
                        target = candidate;
                        break;
                    }
                }
            }
            if (player.getJob() == Job.THUNDERBREAKER4 && VSkillGauge.validHit(player, skill)) {
                session.thunder(now);
            }
            if (player.getJob() == Job.SHADOWER && (skill == 4221001 || skill == 400041039)) {
                Monster best = null;
                for (int oid : hits.keySet()) {
                    Monster mob = session.map.getMonsterByOid(oid);
                    if (mob != null && mob.isAlive() && (best == null || mob.getMaxHp() > best.getMaxHp())) best = mob;
                }
                if (best != null) session.gauge.wound(best.getObjectId(), now);
            }
            if (player.getJob() == Job.BLADE_MASTER && (skill == 4341004 || skill == 4341009)) {
                session.start(PHANTOM, 0, skill);
            }
            if (player.getJob() == Job.ARAN4) {
                session.stance.hit();
                // 083 的 21120002 是超摆，不能作为 282 的比耀德被动。必须实际学会并命中完整三段。
                if (skill == 21121022 && player.getSkillLevel(skill) >= 30) {
                    if (session.gauge.beyond == 3 && now < session.gauge.beyondUntil) {
                        session.start(TIGER, 0, skill);
                        session.gauge.beyond = 0;
                    } else {
                        session.gauge.beyond = 1;
                    }
                } else if (skill == 21121016 && session.gauge.beyond == 1 && now < session.gauge.beyondUntil) {
                    session.gauge.beyond = 2;
                } else if (skill == 21121017 && session.gauge.beyond == 2 && now < session.gauge.beyondUntil) {
                    session.gauge.beyond = 3;
                } else {
                    session.gauge.beyond = 0;
                }
                session.gauge.beyondUntil = now + 3000;
            }
            if (player.getJob() == Job.DAWNWARRIOR4 && skill > 0) {
                if (session.stance.active(VSkillStance.MOON) || player.hasActiveBuff(VSkillStance.MOON) || player.hasActiveBuff(11101032)) {
                    session.start(FLARE, 0, VSkillStance.MOON);
                } else if (session.stance.active(VSkillStance.SUN) || player.hasActiveBuff(VSkillStance.SUN) || player.hasActiveBuff(11101033)) {
                    session.start(FLARE, 0, VSkillStance.SUN);
                }
            }
            for (var cast : List.copyOf(session.active.values())) {
                if (!cast.valid()) {
                    cast.stop();
                    continue;
                }
                if (!cast.passive) cast.direct(skill, target, hits);
            }
            if (skill > 0 || skill == 0 && player.getJob() == Job.THUNDERBREAKER4) {
                session.onDirectHit(skill, target);
            }
        }
    }

    // 玛哈与芬里尔只把实扣目标传给极冰风暴，不重复计连击或推进比耀德。
    static void blizzardHit(Character owner, MapleMap map, int id, Map<Integer, Integer> hits) {
        if (id != VSkillPattern.MAHA.id && id != TIGER.id) return;
        var session = SESSIONS.get(owner);
        if (session == null || session.map != map || hits.isEmpty()) return;
        synchronized (session) {
            var storm = session.active.get(BLIZZARD);
            if (storm != null && session.ready()) storm.direct(id, null, hits);
        }
    }

    /** 只从旧技能真实伤害回执接收命中。避免普通攻击和追击互相触发。 */
    static void linked(Character owner, int id, Map<Integer, Integer> targets) {
        if (id == 400041039) {
            ownerHit(owner, id, targets);
            return;
        }
        var session = SESSIONS.get(owner);
        if (session == null || targets.isEmpty()) return;
        synchronized (session) {
            var cast = session.active.get(INSTINCT);
            if (cast != null && cast.valid()) {
                cast.direct(id, session.map.getMonsterByOid(targets.keySet().iterator().next()), targets);
            }
        }
    }

    private static Session batSession(Character owner) {
        if (!ShadowBat.nightWalker(owner) || owner.getMap() == null || !owner.isLoggedInWorld()) return null;
        return SESSIONS.computeIfAbsent(owner, player -> new Session(player, CLOCK, System.currentTimeMillis()));
    }

    static int batMode(Character owner, int requested) {
        var session = batSession(owner);
        if (session == null) return -1;
        synchronized (session) {
            return session.bats.select(requested);
        }
    }

    static boolean toggleBat(Character owner, int desired) {
        var session = batSession(owner);
        if (session == null) return false;
        synchronized (session) {
            return session.bats.toggle(desired);
        }
    }

    static int markIgnore(Character owner, Monster mob) {
        var session = SESSIONS.get(owner);
        return session != null && session.map == owner.getMap() ? session.bats.marks.ignore(mob) : 0;
    }

    // 每枚实际打中的投掷物只计一次，不能按目标数或段数复制蝙蝠。
    static void rapidThrow(Character owner, Map<Integer, Integer> landed) {
        if (landed.isEmpty()) return;
        var session = batSession(owner);
        if (session == null) return;
        synchronized (session) {
            session.bats.throwStar(landed);
        }
    }

    // 连续投掷本身不生成影枪。收尾与蝙蝠各自只按实际受击目标触发。
    static void rapidFinish(Character owner, Map<Integer, Integer> landed) {
        rapidThrow(owner, landed);
        var session = SESSIONS.get(owner);
        if (session == null || landed.isEmpty()) return;
        synchronized (session) {
            var spear = session.active.get(SPEAR);
            if (spear != null) spear.shadowSpears(landed);
        }
    }

    static boolean shadowSpearActive(Character owner) {
        var session = SESSIONS.get(owner);
        if (session == null) return false;
        synchronized (session) {
            var spear = session.active.get(SPEAR);
            return spear != null && spear.valid();
        }
    }

    static void fusion(Character owner) {
        var session = SESSIONS.get(owner);
        if (session == null) return;
        synchronized (session) {
            var cast = session.active.get(BREAK);
            if (cast != null && cast.valid() && cast.rule == BREAK) cast.transform(BREATH);
        }
    }

    static int incoming(Character owner, int damage) {
        var session = SESSIONS.get(owner);
        if (session == null || damage <= 0) return damage;
        synchronized (session) {
            long now = session.time();
            if (!session.present()) return damage;
            if (now < session.gauge.protectedUntil) return 0;
            for (var cast : List.copyOf(session.active.values())) {
                if (cast.valid() && !cast.passive) damage = cast.incoming(damage);
                if (damage <= 0) return 0;
            }
            return damage;
        }
    }

    private record Boost(long end, double damage, int attackPercent) {}
    private record Bonuses(double stance, List<Boost> skills) {}

    private record Charge(Monster target, long end) {}

    static double multiplier(Character owner, Monster target, Element element, boolean magic) {
        return multiplier(owner, target, element, magic, 0);
    }

    static double multiplier(Character owner, Monster target, Element element, boolean magic, int skill) {
        var session = SESSIONS.get(owner);
        if (session == null || owner.getMap() != session.map) return 1;
        var bonuses = session.bonuses;
        double multiplier = bonuses.stance();
        int attackPercent = 0;
        if (!bonuses.skills().isEmpty()) {
            // 定时器延迟清理时，后续命中仍必须遵守每个增益自己的截止时间。
            long now = session.time();
            for (var boost : bonuses.skills()) {
                if (now >= boost.end()) continue;
                multiplier *= boost.damage();
                attackPercent += boost.attackPercent();
            }
        }
        if (!magic && attackPercent > 0) {
            // 潜能物攻已计入主伤。indiePadR 与它加算，只补差额，避免把物攻再乘一次。
            var profile = owner.getCombatStatProfile();
            double applied = profile == null ? 1.0 : profile.attackPercentMultiplier(false);
            if (applied > 0) multiplier *= 1 + attackPercent / (100.0 * applied);
        }
        if (element == Element.LIGHTING && session.conducts(target, skill)) multiplier *= 1.12;
        return multiplier;
    }

    static final class Session {
        final Character owner;
        final MapleMap map;
        final VSkillGauge gauge;
        final VSkillStance stance;
        final ShadowBat bats = new ShadowBat(this);
        final LongSupplier clock;
        final long offset;
        final Map<VSkillRule, VSkillSeries> active = new EnumMap<>(VSkillRule.class);
        final Set<VSkillTimeline> lingering = new HashSet<>();
        private volatile Bonuses bonuses = new Bonuses(1, List.of());
        private volatile Charge charge;

        void attach(Monster target, long end) {
            charge = new Charge(target, end);
        }

        void detach() {
            charge = null;
        }

        // 触电只增幅本施法者的其他雷击。读取同一快照，不让迟到的清理或复用的 OID 延长附着。
        private boolean conducts(Monster target, int skill) {
            Charge current = charge;
            if (current == null || target == null || target != current.target() || time() >= current.end()) return false;
            if (skill == JUPITER.id || skill == 400021112 || skill == 2241503 || skill == 2241504) return false;
            return target.isAlive() && map.getMonsterByOid(target.getObjectId()) == target;
        }

        Session(Character player, LongSupplier clock, long serverTime) {
            this.owner = player;
            this.map = player.getMap();
            this.clock = clock;
            this.offset = serverTime - clock.getAsLong();
            gauge = GAUGES.computeIfAbsent(player, key -> new VSkillGauge());
            stance = new VSkillStance(this);
        }

        long time() {
            return clock.getAsLong();
        }

        boolean present() {
            return SESSIONS.get(owner) == this && map != null && map == owner.getMap()
                    && owner.isLoggedInWorld() && owner.isAlive() && !owner.isChangingMaps()
                    && map.getCharacterById(owner.getId()) == owner && !map.isOwnershipRestricted(owner);
        }

        boolean ready() {
            return present() && !owner.hasDisease(Disease.SEAL) && !owner.hasDisease(Disease.STUN);
        }

        void updateBonus() {
            var boosts = active.values().stream().filter(cast -> cast.bonus != 0)
                    .map(cast -> new Boost(cast.end, 1 + cast.bonus / 100.0,
                            cast.rule == QUIVER ? 5 + cast.level / 2 : 0)).toList();
            bonuses = new Bonuses(stance.multiplier(), boosts);
        }

        void thunder(long now) {
            gauge.linkedAttack(now);
            if (gauge.spearChain >= 9 && start(LIGHTNING_SPEAR, 0, 1)) gauge.spearChain = 0;
        }

        // 箭雨、焰箭、残影分身只把真实命中传给残影之矢，避免递归触发其他追击。
        void bowHit(int child) {
            var arrows = active.get(AFTERIMAGE);
            if (arrows != null) arrows.extendAfterimage(child);
            else onDirectHit(child, null);
        }

        /** 被动不扣第二份费用，也不重新登记母技冷却。只在真实攻击命中后检查。 */
        void onDirectHit(int attack, Monster target) {
            VSkillRule rule = switch (owner.getJob()) {
                case BOWMASTER -> AFTERIMAGE;
                case NIGHTLORD -> THROWING_TALISMAN;
                case THUNDERBREAKER4 -> LIGHTNING;
                case WINDARCHER4 -> WIND_WALL;
                default -> null;
            };
            if (rule == null || active.containsKey(rule) || !ready() || !rule.accepts(owner)
                    || owner.getSkillLevel(rule.id) < 1) return;
            long now = time();
            if (rule == AFTERIMAGE) {
                if (!VSkillSeries.afterimageSource(attack)) return;
                if (!owner.skillIsCooling(rule.id)) {
                    gauge.arrows = 0;
                    return;
                }
                if (++gauge.arrows < 10) return;
            } else if (rule == THROWING_TALISMAN) {
                if (!VSkillSeries.throwing(attack) || now < gauge.talismanAt) return;
            } else if (rule == LIGHTNING) {
                if (!owner.skillIsCooling(rule.id) || !gauge.lightningReady(now, true)) return;
            } else if (now < gauge.windAt) return;

            var skill = SkillFactory.getSkill(rule.id);
            int level = VSkillUse.level(owner, skill);
            if (level < 1 || level > 30) return;
            var effect = skill.getEffect(level);
            if (effect == null || effect.getSourceId() != rule.id || effect.getDamage() < 1) return;
            var proc = new VSkillSeries(this, rule, level, effect, attack);
            if (!proc.preparePassive(target)) return;
            active.put(rule, proc);
            try {
                proc.openPassive();
            } catch (RuntimeException ex) {
                proc.stop();
                throw ex;
            }
        }

        boolean start(VSkillRule rule, int direction, int trigger) {
            if (active.containsKey(rule) || rule.existing() || rule.child() || rule.triggered() != (trigger != 0)
                    || !rule.accepts(owner) || owner.skillIsCooling(rule.id)) return false;
            var skill = SkillFactory.getSkill(rule.id);
            int level = VSkillUse.level(owner, skill);
            if (level < 1 || level > 30 || owner.getSkillLevel(rule.id) < level) return false;
            var effect = skill.getEffect(level);
            if (effect == null || effect.getSourceId() != rule.id || rule.duration(effect) <= 0
                    || effect.getDamage() <= 0 || effect.getAttackCount() <= 0 || effect.getAttackCount() > 15
                    || effect.getMobCount() <= 0 || effect.getMobCount() > 15
                    || rule.duration(effect) > 120000 && rule != SILHOUETTE
                    || effect.getCooldown() <= 0 && rule != GALE && rule != TIGER) return false;
            long now = time();
            int count = gauge.required(rule, direction);
            int available = count == 0 ? 0 : gauge.charges(rule, now);
            if (count > available || !prerequisites(rule, trigger)) return false;
            var cast = new VSkillSeries(this, rule, level, effect, trigger);
            cast.strength = rule == SHARK ? available : rule == FLAME ? direction : count;
            if (!cast.prepare()) return false;
            if (rule.job == Job.ZERO) {
                if (!ZeroTimeForce.spend(owner, rule.id)) return false;
            } else if (rule != SILHOUETTE && (effect.getMpCon() <= 0 || !effect.canPayVSkillCost(owner))) return false;
            if (rule == DEAD_EYE && !consumeAmmo(true, 1, effect)) return false;
            if (rule.job != Job.ZERO && rule != DEAD_EYE && rule != SILHOUETTE && !effect.applyTo(owner)) return false;
            gauge.spend(rule, count, now);
            if (rule == AFTERIMAGE) gauge.arrows = 0;
            if (rule == THROWING_TALISMAN) gauge.talismanAt = cast.end + 10_000;
            if (rule == ADRENALINE) stance.consume();
            active.put(rule, cast);
            try {
                if (rule != JUPITER) cooldown(rule, cast.cooldown(), now);
                cast.open();
                VCoreEvents.skill(owner);
                return true;
            } catch (RuntimeException ex) {
                cast.stop();
                throw ex;
            }
        }

        void cooldown(VSkillRule rule, long duration, long now) {
            if (duration <= 0) return;
            owner.sendPacket(PacketCreator.skillCooldown(rule.id, (int) Math.ceilDiv(duration, 1000L)));
            owner.addCooldown(rule.id, offset + now, duration);
        }

        int adrenalineSource() {
            if (owner.hasActiveBuff(21120003)) return 21120003;
            return owner.hasActiveBuff(21110016) ? 21110016 : stance.adrenaline();
        }

        boolean summoned(int id) {
            var summon = owner.getSummonByKey(id);
            return summon != null && summon.getOwner() == owner && summon.getSkill() == id
                    && summon.getPosition() != null && map.getMapObject(summon.getObjectId()) == summon;
        }

        private boolean prerequisites(VSkillRule rule, int trigger) {
            if ((rule == ASSAULT || rule == DASH) && FieldLimit.MOVEMENTSKILLS.check(map.getFieldLimit())) return false;
            if ((rule == BREAK || rule == BEHOLDER || rule == IFRIT || rule == FLAME || rule == SERVANT)
                    && FieldLimit.SUMMON.check(map.getFieldLimit())) return false;
            return switch (rule) {
                case INSTINCT -> owner.getSkillLevel(1121008) >= 30 && owner.getBuffedValue(BuffStat.COMBO) != null && owner.getBuffedValue(BuffStat.COMBO) > 1;
                case BEHOLDER -> summoned(1321007);
                case IFRIT -> owner.getSkillLevel(2121005) >= 30 && summoned(2121005);
                case FLAME -> summoned(12001004) || summoned(12111004);
                case PHANTOM -> (trigger == 4341004 || trigger == 4341009) && owner.getSkillLevel(4341004) >= 30
                        && owner.getSkillLevel(4341009) >= 30;
                case LIGHTNING_SPEAR -> gauge.spearChain >= 9;
                case FLARE -> trigger == VSkillStance.MOON || trigger == VSkillStance.SUN;
                case SHADOW_BITE -> owner.learnedSkillRank(14120008) >= 30;
                case LIMIT, JOIN, FLASH, WEAPON -> ZeroTimeForce.canPay(owner, rule.id);
                case TIGER -> trigger == 21121022 && gauge.beyond == 3 && time() < gauge.beyondUntil
                        && owner.getSkillLevel(21121022) >= 30;
                case ADRENALINE -> owner.getSkillLevel(21110016) >= 20 && owner.getSkillLevel(21120003) >= 30
                        && owner.getSkillLevel(21120064) >= 1 && adrenalineSource() != 0;
                case AWAKENING -> false;
                default -> true;
            };
        }

        boolean consumeAmmo(boolean bullet, int count, StatEffect cost) {
            if (owner.getBuffedValue(BuffStat.SOULARROW) != null || owner.getBuffedValue(BuffStat.SHADOW_CLAW) != null) {
                return cost == null || cost.applyTo(owner);
            }
            var bag = owner.getInventory(InventoryType.USE);
            if (bag == null) return false;
            bag.lockInventory();
            try {
                for (var item : bag.list()) {
                    if (item.getQuantity() < count || !(bullet ? ItemConstants.isBullet(item.getItemId())
                            : ItemConstants.isThrowingStar(item.getItemId()))) continue;
                    if (cost != null && !cost.applyTo(owner)) return false;
                    InventoryManipulator.removeFromSlot(owner.getClient(), InventoryType.USE, item.getPosition(),
                            (short) count, false, true);
                    return true;
                }
                return false;
            } finally {
                bag.unlockInventory();
            }
        }
    }
}
