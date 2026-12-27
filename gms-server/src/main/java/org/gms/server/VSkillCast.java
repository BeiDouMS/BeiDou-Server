package org.gms.server;

import org.gms.client.BuffStat;
import org.gms.client.Character;
import org.gms.client.CannoneerSkillUse;
import org.gms.client.Disease;
import org.gms.client.Job;
import org.gms.client.SkillFactory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.constants.id.ItemId;
import org.gms.constants.inventory.ItemConstants;
import org.gms.constants.skills.Bishop;
import org.gms.constants.skills.Marksman;
import org.gms.client.VSkillUse;
import org.gms.constants.skills.Crusader;
import org.gms.constants.skills.Hero;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.OutPacket;
import org.gms.server.maps.FieldLimit;
import org.gms.server.maps.MapleMap;
import org.gms.service.VCoreEvents;
import org.gms.util.PacketCreator;
import org.gms.util.Pair;

import java.awt.Point;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;

import static org.gms.server.VSkillPattern.*;

/**
 * XY 的 282 五转持续攻击。每个角色至多一个按键攻击，多种召唤、队伍祈祷可分别计时。
 * 客户端发按下、松开和重按，定点、持续时间、段数与收尾伤害均由服务端决定。
 */
public final class VSkillCast {
    static final int START = 0, ATTACK = 1, FINISH = 2, EXTEND = 3, OPEN = 4, WINDUP = 5, STAGE = 6;
    private record Slot(int cid, int kind) {}
    private static final ConcurrentHashMap<Slot, VSkillCast> ACTIVE = new ConcurrentHashMap<>();
    private static final List<Integer> SLOTS = java.util.Arrays.stream(VSkillPattern.values())
            .map(VSkillCast::group).distinct().toList();

    private static int group(VSkillPattern pattern) {
        return pattern.sequence() || pattern.summon() || pattern == PRAYER ? pattern.source() : 0;
    }

    private final Slot slot;
    private int swaps;
    private long moveReady;
    private final VSkillZodiac zodiac;
    private int embers;
    private int rebounds;
    private long nextHealing;
    private long lastTrigger;
    private Point bounce;
    private volatile long invincibleUntil;
    private static final VSkillLightCharges LIGHT = new VSkillLightCharges();
    private static final CannonAmmunition CANNON_SHOTS = new CannonAmmunition(2, 30_000);

    private final Character owner;
    private final int cid;
    private final MapleMap field;
    private final int level;
    private final StatEffect cost;
    private final StatEffect child;
    private final LongSupplier clock;
    private final long serverTime;
    private final long start;
    private final VSkillHit hit;
    private final AtomicBoolean settled = new AtomicBoolean();
    private final AtomicBoolean stopped = new AtomicBoolean();

    private volatile VSkillPattern pattern;
    private StatEffect attack;
    private Point anchor;
    private boolean left;
    private volatile long deadline;
    private long first;
    private long next;
    private int pulseCount;
    private int lightSpent;
    private VSkillFlight flight;
    private VSkillSerpent serpent;
    private StatEffect[] elements;
    private int elementalHits;
    private VSkillPoison poison;
    private boolean secondStage;
    private boolean winding;
    private int finishIndex;
    private volatile boolean finishing;
    private volatile boolean paid;
    private volatile boolean announced;
    private long generation;
    private volatile ScheduledFuture<?> task;

    private VSkillCast(Character owner, VSkillPattern pattern, int level, StatEffect cost, StatEffect child,
                       long now, LongSupplier clock) {
        this.owner = owner;
        this.cid = owner.getId();
        this.slot = new Slot(cid, group(pattern));
        this.field = owner.getMap();
        this.pattern = pattern;
        this.zodiac = pattern == ZODIAC ? new VSkillZodiac() : null;
        this.level = level;
        this.cost = cost;
        this.child = child;
        this.serverTime = now;
        this.clock = clock;
        this.start = clock.getAsLong();
        this.hit = new VSkillHit(owner, field, level);
    }

    /** 隐藏攻击由持有者的施放状态调用，不能用普通攻击包或独立技能记录触发。 */
    public static boolean handles(int id) {
        if (VSkillExpansion.handles(id)) return true;
        return switch (id) {
            case 400011069, 400051071, 400041060, 400040006, 400011089, 400031016,
                    400021033, 400021093, 400051081, 400011125, 400011126,
                    400051049, 400051050, 400041043, 400021013, 400021014, 400021015,
                    400021102, 400021103, 5341500, 5341501, 5341502, 5341503, 400051039 -> true;
            default -> VSkillUse.isFifthJob(id) && of(id) != null;
        };
    }

    public static void aim(Character owner, long now, Point aim) {
        VSkillExpansion.use(owner, 400031006, now, () -> TimeUnit.NANOSECONDS.toMillis(System.nanoTime()), 0, aim);
    }

    public static void use(Character owner, int id, long now) {
        use(owner, id, now, false);
    }

    public static void use(Character owner, int id, long now, boolean relocate) {
        use(owner, id, now, relocate ? -1 : 0);
    }

    public static void use(Character owner, int id, long now, int vertical) {
        use(owner, id, now, () -> TimeUnit.NANOSECONDS.toMillis(System.nanoTime()), vertical);
    }

    static void use(Character owner, int id, long now, LongSupplier clock) {
        use(owner, id, now, clock, false);
    }

    static void use(Character owner, int id, long now, LongSupplier clock, boolean relocate) {
        use(owner, id, now, clock, relocate ? -1 : 0);
    }

    static void use(Character owner, int id, long now, LongSupplier clock, int vertical) {
        if (VSkillExpansion.handles(id)) {
            VSkillExpansion.use(owner, id, now, clock, vertical, null);
            return;
        }
        var requested = of(id);
        if (requested == null || vertical < -1 || vertical > 1) {
            reject(owner, id);
            return;
        }
        var previous = ACTIVE.get(new Slot(owner.getId(), group(requested)));
        if (previous != null && previous.owner == owner) {
            if (previous.reuse(requested, vertical == -1)) return;
        }
        var skill = SkillFactory.getSkill(requested.source());
        int level = CannoneerSkillUse.handles(id) ? CannoneerSkillUse.level(owner, skill, true)
                : VSkillUse.level(owner, skill);
        if (level < 1 || level > 30 || !requested.accepts(owner) || owner.skillIsCooling(requested.source())) {
            reject(owner, id);
            return;
        }
        StatEffect cost = skill.getEffect(level);
        StatEffect child = requested.child() == 0 ? null : effect(requested.child(), level);
        // 032 的 attackCount=1250 是每点队伍增幅的智力成本，实际攻击读取 033。
        if ((requested == ANGEL ? cost == null || cost.getAttackCount() != 1250 : !usable(cost))
                || cost.getMpCon() <= 0 || requested.child() != 0 && !usable(child)
                || requested != VORTEX && !requested.sword() && cost.getCooldown() <= 0
                || requested.sword() && cost.getX() != 120) {
            reject(owner, id);
            return;
        }
        var cast = new VSkillCast(owner, requested, level, cost, child, now, clock);
        if (ACTIVE.putIfAbsent(cast.slot, cast) != null) {
            owner.sendPacket(PacketCreator.enableActions());
            return;
        }
        cast.begin(vertical);
    }

    private static StatEffect effect(int id, int level) {
        var skill = SkillFactory.getSkill(id);
        return skill == null || level > skill.getMaxLevel() ? null : skill.getEffect(level);
    }

    private static boolean usable(StatEffect effect) {
        return effect != null && effect.getDamage() > 0 && effect.getAttackCount() > 0 && effect.getAttackCount() <= 15
                && effect.getMobCount() > 0 && effect.getMobCount() <= 15;
    }

    private static void reject(Character owner, int id) {
        owner.sendPacket(PacketCreator.skillCancel(owner, id));
        owner.sendPacket(PacketCreator.enableActions());
    }

    private boolean live() {
        return !stopped.get() && ACTIVE.get(slot) == this && field != null && owner.getMap() == field
                && owner.isLoggedInWorld() && owner.isAlive() && !owner.isChangingMaps()
                && field.getCharacterById(cid) == owner && !field.isOwnershipRestricted(owner)
                && (!pattern.summon() || !FieldLimit.SUMMON.check(field.getFieldLimit()))
                && pattern.accepts(owner) && owner.getSkillLevel(pattern.source()) >= level;
    }

    private boolean impaired() {
        return owner.hasDisease(Disease.SEAL) || owner.hasDisease(Disease.STUN);
    }

    private boolean pay() {
        return cost.canPayVSkillCost(owner) && cost.applyTo(owner);
    }

    private synchronized void begin(int vertical) {
        boolean started = false;
        try {
            if (!live() || impaired() || owner.skillIsCooling(pattern.source())) return;
            int lights = pattern == DIVINE ? LIGHT.available(cid, start) : 0;
            if (pattern == DIVINE && lights <= 0 || !select(pattern, lights, start)) return;
            if (pattern == ANGEL && owner.getSummonByKey(Bishop.BAHAMUT) != null) return;
            if (pattern == SHADOW && FieldLimit.MOVEMENTSKILLS.check(field.getFieldLimit())) return;
            if (pattern == ELEMENTAL) {
                elements = new StatEffect[]{cost, effect(400021013, level), effect(400021014, level), effect(400021015, level)};
                for (var wave : elements) if (!usable(wave)) return;
            }
            if (pattern.flight()) {
                flight = new VSkillFlight(pattern, anchor, left, vertical, start);
                hit.flight(flight);
            }
            if (pattern == CHAIN) poison = new VSkillPoison(field);
            if (pattern == SERPENT) serpent = new VSkillSerpent(start, cost.getCooldown());
            if (pattern == CANNON_BALL && CANNON_SHOTS.waitMillis(cid, start) > 0) return;
            if (pattern == TRIGGER || pattern == NAUTILUS || pattern == SHURIKEN) {
                if (!payAmmo()) return;
            } else if (!pay()) return;
            paid = true;
            if (pattern == CANNON_BALL) CANNON_SHOTS.consume(cid, start);
            if (pattern == DIVINE) {
                if (!LIGHT.consume(cid, start)) return;
                lightSpent = 1;
            }
            if (pattern.coolOnStart()) cooldown(start);
            if (!live()) return;
            if (pattern == ELEMENTAL) VSkillExpansion.fusion(owner);
            if (pattern.sword()) fillCombo();
            if (pattern == ECLIPSE || pattern == NAUTILUS) invincibleUntil = start + 3000;
            if (pattern.cannonBurst()) invincibleUntil = start + CannonBurst.protectedMillis(pattern);
            if (pattern == SHADOW) moveReady = start + 1500;
            if (pattern == ANGEL) nextHealing = start + 5000;
            if (pattern == ZODIAC || pattern == SALAMANDER || pattern == SHADOW || pattern == SPLIT) next = deadline;
            if (pattern == POOL_MAKER) VSkillAuras.bombardment(owner, level);
            if (pattern == PRAYER) {
                owner.dispelDebuffs();
                VSkillAuras.pray(owner, level, false);
            }
            announced = true;
            if (flight != null) send(START, flight.position(), left, flight.destination());
            else send(START, anchor, left, List.of());
            VCoreEvents.skill(owner);
            // 282 Tms282BladeTempest 使用起手一次付费额度，后续每次攻击再收 MP。
            if (pattern == TEMPEST) strike(OPEN, child, false);
            arm();
            started = true;
        } finally {
            if (!started) stop();
        }
    }

    /** 复用本服枪弹等级规则。弹药不足时，不能先扣蓝再发现射击失败。 */
    private boolean payAmmo() {
        if (pattern == TRIGGER && cost.getBulletConsume() != 1) return false;
        if (owner.getBuffedValue(BuffStat.SOULARROW) != null || owner.getBuffedValue(BuffStat.SHADOW_CLAW) != null) {
            return pay();
        }
        var inventory = owner.getInventory(InventoryType.USE);
        inventory.lockInventory();
        try {
            for (var item : inventory.list()) {
                int id = item.getItemId();
                if (item.getQuantity() < 1) continue;
                if (pattern == SHURIKEN) {
                    if (!ItemConstants.isThrowingStar(id)
                            || (id == ItemId.HWABI_THROWING_STARS || id == ItemId.BALANCED_FURY) && owner.getLevel() < 70
                            || id == ItemId.CRYSTAL_ILBI_THROWING_STARS && owner.getLevel() < 50) continue;
                } else if (!ItemConstants.isBullet(id)) continue;
                else if (id == ItemId.BLAZE_CAPSULE || id == ItemId.GLAZE_CAPSULE) {
                    if (owner.getLevel() < 70) continue;
                } else if (owner.getLevel() <= (id % 10) * 20 + 9) continue;
                if (!pay()) return false;
                InventoryManipulator.removeFromSlot(owner.getClient(), InventoryType.USE, item.getPosition(),
                        (short) 1, false, true);
                return true;
            }
            return false;
        } finally {
            inventory.unlockInventory();
        }
    }

    /** 位置交换不接受客户端坐标。只有此前在同一张图由服务器登记的影子可供交换。 */
    private void swap(long now, boolean relocate) {
        if (impaired() || FieldLimit.MOVEMENTSKILLS.check(field.getFieldLimit())) return;
        Point here = new Point(owner.getPosition());
        if (relocate) {
            if (now < moveReady) return;
            moveReady = now + 1500;
            anchor = here;
            left = owner.isFacingLeft();
            send(START, anchor, left, List.of());
        } else if (swaps < 3) {
            Point destination = anchor;
            if (here.equals(destination)) return;
            swaps++;
            anchor = here;
            owner.markTeleportLikeMove(here, destination);
            field.movePlayer(owner, new Point(destination));
            send(OPEN, destination, left, List.of(here));
        }
    }

    private void fillCombo() {
        Long since = owner.getBuffedStarttime(BuffStat.COMBO);
        if (since == null) return;
        int baseLevel = owner.getSkillLevel(Crusader.COMBO);
        int advancedLevel = owner.getSkillLevel(Hero.ADVANCED_COMBO);
        var combo = baseLevel > 0 ? effect(Crusader.COMBO, baseLevel) : null;
        var top = advancedLevel > 0 ? effect(Hero.ADVANCED_COMBO, advancedLevel) : combo;
        if (combo == null || top == null || top.getX() <= 0) return;
        int remaining = (int) (combo.getDuration() - (serverTime - since));
        if (remaining <= 0) return;
        int orbs = top.getX() + 1;
        var stats = List.of(new Pair<>(BuffStat.COMBO, orbs));
        owner.setBuffedValue(BuffStat.COMBO, orbs);
        owner.sendPacket(PacketCreator.giveBuff(Crusader.COMBO, remaining, stats));
        field.broadcastMessage(owner, PacketCreator.giveForeignBuff(cid, stats), false);
    }

    /** 英雄两形态沿用首次的起点，不能通过切换刷新时长或重复收取消耗。 */
    private boolean select(VSkillPattern requested, int lights, long now) {
        StatEffect form = requested == FIXED_SOUL ? effect(requested.id, level)
                : requested.primary() == 0 ? cost : effect(requested.primary(), level);
        if (requested != ANGEL && !usable(form)) return false;
        int duration = requested.lifetime(form, lights);
        if (duration <= 0 || duration > 120_000 && requested != SERPENT) return false;
        long until = start + duration + (requested.sequence() || requested.summon() || requested == PRAYER ? 0 : requested.prepare);
        if (until <= now) return false;
        pattern = requested;
        attack = form;
        anchor = new Point(owner.getPosition());
        left = owner.isFacingLeft();
        first = now + requested.prepare;
        deadline = until;
        next = first;
        winding = false;
        pulseCount = 0;
        return true;
    }

    /** 返回 false 表示允许为同一角色重新申请一次完整施放（重置魔力漩涡）。 */
    private synchronized boolean reuse(VSkillPattern requested, boolean relocate) {
        if (stopped.get()) return false;
        try {
            long now = clock.getAsLong();
            if (!announced || !live()) {
                stop();
            } else if (!finishing && now >= deadline && !(pattern == ELEMENTAL && allowLastPulse(now))) {
                finish(now);
            } else if (!finishing && requested.sword() && pattern.sword() && requested != pattern && !impaired()) {
                if (select(requested, 0, now)) {
                    send(START, anchor, left, List.of());
                    arm();
                } else if (requested == SOUL) {
                    stop();
                }
            } else if (!finishing && requested == pattern) {
                switch (pattern) {
                    case VORTEX -> {
                        if (now - start >= 1000 && !impaired() && cost.canPayVSkillCost(owner)) {
                            stop();
                            return false;
                        }
                    }
                    case RAPID -> {
                        if (!impaired() && deadline < first + 2400) {
                            deadline = Math.min(first + 2400, deadline + 300);
                            send(EXTEND, origin(), facing(), List.of());
                            arm();
                        }
                    }
                    case OMEN, PUNCH, ECLIPSE -> finish(now);
                    case SHADOW -> swap(now, relocate);
                    case BARRAGE, SERPENT -> stop();
                    case SHURIKEN -> {
                        if (!impaired() && flight.freeze(now)) {
                            secondStage = true;
                            deadline = now + 2000;
                            next = now + 180;
                            send(STAGE, flight.position(), left, List.of());
                            arm();
                        }
                    }
                    default -> { }
                }
            }
            owner.sendPacket(PacketCreator.enableActions());
            return true;
        } catch (RuntimeException e) {
            stop();
            throw e;
        }
    }

    /** CANCEL_BUFF 只认本人当前的按住型主技能。隐藏攻击、其他角色实例或旧按键不收尾。 */
    public static void release(Character owner, int id) {
        VSkillExpansion.release(owner, id);
        var cast = ACTIVE.get(new Slot(owner.getId(), 0));
        if (cast == null || cast.owner != owner) return;
        synchronized (cast) {
            if (cast.pattern.id == id && cast.pattern.hold() && cast.announced && !cast.finishing) {
                try {
                    if (cast.live() && !cast.impaired()) cast.finish(cast.clock.getAsLong());
                    else cast.stop();
                } catch (RuntimeException e) {
                    cast.stop();
                    throw e;
                }
            }
        }
    }

    /** 学习技能菜单仅切换本次黑暗精灵召唤的模式，不写入缺少资源的高版技能。 */
    public static int batMode(Character owner) {
        return VSkillExpansion.batMode(owner, -1);
    }

    /** 快捷键与技能菜单共用同一个召唤会话；只有快捷键重按才关闭。动作解锁由入口负责。 */
    public static boolean toggleBat(Character owner, int desired) {
        return VSkillExpansion.toggleBat(owner, desired);
    }

    public static boolean setBatMode(Character owner, int mode) {
        return mode >= 0 && mode <= 2 && VSkillExpansion.batMode(owner, mode) == mode;
    }

    /** 仅跟随形态由主人攻击技能触发。攻击伤害由本类统一结算，不递归触发自身。 */
    public static void ownerAttacked(Character owner, int skill) {
        // 此重载由已逐次确认实扣的内部入口使用。
        ownerHit(owner, skill, java.util.Map.of());
    }

    public static void ownerAttacked(Character owner, int skill, java.util.Map<Integer, Integer> targets) {
        if ((owner.getJob() == Job.EVAN9 || owner.getJob() == Job.EVAN10)
                && targets.values().stream().noneMatch(n -> n > 0)) return;
        ownerHit(owner, skill, targets);
    }

    private static void ownerHit(Character owner, int skill, java.util.Map<Integer, Integer> targets) {
        if (!handles(skill)) VSkillExpansion.ownerHit(owner, skill, targets);
        if (skill <= 0 || handles(skill) && skill != INFERNO.id && skill != 400031056) return;
        if (owner.getJob() == Job.MARKSMAN || owner.getJob() == Job.BLAZEWIZARD4
                || owner.getJob() == Job.EVAN9 || owner.getJob() == Job.EVAN10) {
            var kind = switch (owner.getJob()) {
                case MARKSMAN -> SPLIT;
                case BLAZEWIZARD4 -> SALAMANDER;
                default -> ZODIAC;
            };
            var proc = ACTIVE.get(new Slot(owner.getId(), kind.id));
            if (proc != null && proc.owner == owner) proc.trigger(skill, targets);
            return;
        }
        var cast = ACTIVE.get(new Slot(owner.getId(), SOUL.id));
        if (cast == null || cast.owner != owner || cast.pattern != SOUL) return;
        synchronized (cast) {
            long now = cast.clock.getAsLong();
            if (cast.pattern != SOUL || !cast.announced || cast.winding || now < cast.next
                    || now >= cast.deadline || !cast.live()) return;
            try {
                cast.prepareHit(now);
                cast.arm();
            } catch (RuntimeException e) {
                cast.stop();
                throw e;
            }
        }
    }

    private synchronized void trigger(int skill, java.util.Map<Integer, Integer> targets) {
        long now = clock.getAsLong();
        if (!announced || now >= deadline || !live()) return;
        switch (pattern) {
            case SPLIT -> {
                if (skill != Marksman.PIERCING_ARROW && skill != Marksman.SNIPE
                        && skill != 400031055 && skill != 400031056) return;
                for (int oid : targets.keySet()) {
                    var enemy = field.getMonsterByOid(oid);
                    if (enemy == null || enemy.getPosition() == null) continue;
                    Point point = new Point(enemy.getPosition());
                    boolean direction = facing();
                    var result = hit.apply(pattern, child, ATTACK, point, direction, false, 0, this::live);
                    if (!result.isEmpty() && live()) send(ATTACK, point, direction, result);
                    break;
                }
            }
            case SALAMANDER -> {
                if (next != deadline || now < lastTrigger || !hit.hasTarget(pattern, origin(), true)
                        || owner.getMp() < 100 || !owner.applyHpMpChange(0, 0, -100)) return;
                pulseCount = 0;
                bounce = null;
                lastTrigger = now + 360;
                next = now + 210; // 282 SecondAtom.enableDelay
                arm();
            }
            case ZODIAC -> {
                if (zodiac.ordinary(skill)) releaseZodiac(now);
            }
            default -> { }
        }
    }

    /** 只接收元素灭杀破及龙神融合实扣后的回调，不再走普通命中分发或扣费。 */
    static void zodiacWave(Character owner, int skill, int index) {
        var cast = ACTIVE.get(new Slot(owner.getId(), ZODIAC.id));
        if (cast == null || cast.owner != owner || cast.pattern != ZODIAC) return;
        synchronized (cast) {
            long now = cast.clock.getAsLong();
            if (cast.announced && now < cast.deadline && cast.live() && cast.zodiac.wave(skill, index)) {
                cast.releaseZodiac(now);
            }
        }
    }

    private void releaseZodiac(long now) {
        first = now + 1800;
        next = first;
        deadline = now + attack.getDuration();
        send(EXTEND, anchor, left, List.of());
        arm();
    }

    /** 角色死亡、切图、掉线时终止。不触发主动收尾，也不持有玩家锁等待计时器。 */
    public static void leave(Character owner) {
        HeroOrigin.leave(owner);
        for (int kind : SLOTS) {
            var cast = ACTIVE.get(new Slot(owner.getId(), kind));
            if (cast != null && cast.owner == owner) cast.stop();
        }
        VSkillExpansion.leave(owner);
        VSkillAuras.leave(owner);
    }

    private static boolean castingCannon(Character owner, int id) {
        var cast = ACTIVE.get(new Slot(owner.getId(), id));
        return cast != null && cast.owner == owner && cast.announced && !cast.stopped.get()
                && cast.field == owner.getMap() && cast.clock.getAsLong() < cast.invincibleUntil;
    }

    public static int incoming(Character owner, int damage) {
        if (damage <= 0) return damage;
        if (VSkillAuras.protectedByBlast(owner)) return 0;
        if (owner.getJob() == Job.CANNONEER4 && (castingCannon(owner, SUPER_CANNON.id)
                || castingCannon(owner, BARREL_MONKEYS.id))) return 0;
        var eclipse = ACTIVE.get(new Slot(owner.getId(), ECLIPSE.id));
        if (eclipse != null && eclipse.owner == owner && eclipse.announced && !eclipse.stopped.get()
                && eclipse.field == owner.getMap() && eclipse.clock.getAsLong() < eclipse.invincibleUntil) return 0;
        var ship = ACTIVE.get(new Slot(owner.getId(), NAUTILUS.id));
        if (ship != null && ship.owner == owner && ship.announced && !ship.stopped.get()
                && ship.field == owner.getMap() && ship.clock.getAsLong() < ship.invincibleUntil) return 0;
        damage = VSkillExpansion.incoming(owner, damage);
        if (damage <= 0) return damage;
        var spear = ACTIVE.get(new Slot(owner.getId(), SPEAR.id));
        if (spear != null && spear.owner == owner && spear.announced && !spear.stopped.get()
                && spear.field == owner.getMap() && spear.clock.getAsLong() < spear.start + 660) {
            damage = Math.max(1, (int) (damage * 90L / 100L));
        }
        var cast = ACTIVE.get(new Slot(owner.getId(), 0));
        if (cast == null || cast.owner != owner || !cast.announced || cast.stopped.get()
                || cast.field != owner.getMap() || cast.pattern.summon() || cast.clock.getAsLong() >= cast.deadline) {
            return damage;
        }
        if (cast.finishing) return cast.pattern == PUNCH ? 0 : damage;
        if (cast.pattern == TRIGGER) return damage;
        return Math.max(1, damage / 2);
    }

    private void cooldown(long now) {
        if (!paid || !settled.compareAndSet(false, true)) return;
        int seconds = pattern.sword() ? cost.getX() : cost.getCooldown();
        if (seconds <= 0) return;
        // S9 尚无新版战神的斗气爆发和超觉醒姿态。按 282 技能说明走常态冷却。
        if (pattern == MAHA) seconds = Math.max(1, seconds / 2);
        int id = pattern.source();
        long duration = pattern == DIVINE ? 1500 : seconds * 1000L;
        if (pattern == CANNON_BALL) {
            duration = Math.max(500, CANNON_SHOTS.waitMillis(cid, now));
            seconds = (int) Math.ceilDiv(duration, 1000L);
        }
        if (serpent != null) {
            duration = serpent.remainingCooldown(now);
            if (duration <= 0) return;
            seconds = (int) Math.ceilDiv(duration, 1000L);
        }
        if (pattern == TRIGGER) {
            duration -= Math.min(7, pulseCount - rebounds) * 500L;
            seconds = (int) Math.ceilDiv(duration, 1000L);
        }
        owner.sendPacket(PacketCreator.skillCooldown(id, seconds));
        owner.addCooldown(id, serverTime + (now - start), duration);
    }

    private void stop() {
        if (!stopped.compareAndSet(false, true)) return;
        var pending = task;
        if (pending != null) pending.cancel(false);
        try {
            cooldown(clock.getAsLong());
            if (announced) field.broadcastMessage(owner, PacketCreator.skillCancel(owner, pattern.id), true);
            else reject(owner, pattern.id);
        } finally {
            ACTIVE.remove(slot, this);
        }
    }

    private void arm() {
        if (stopped.get()) return;
        long wake = finishing ? next : pattern == SOUL && !winding ? deadline : Math.min(next, deadline);
        if (pattern == ANGEL) wake = Math.min(wake, nextHealing);
        long token = ++generation;
        if (task != null) task.cancel(false);
        task = TimerManager.getInstance().schedule(() -> tick(token), Math.max(1, wake - clock.getAsLong()));
        if (stopped.get()) task.cancel(false);
    }

    /** 单次重新调度。队列延迟时不补发已过期的连击，重按前的旧回调不能再次结算。 */
    private synchronized void tick(long token) {
        if (token != generation || stopped.get()) return;
        try {
            long now = clock.getAsLong();
            if (!live() || !pattern.summon() && impaired()) {
                stop();
                return;
            }
            if (finishing) {
                if (now >= next) {
                    if (pattern == ECLIPSE && pattern.finishingDelay(finishIndex) == 0 || now > deadline + 500) {
                        stop();
                        return;
                    }
                    strike(FINISH, pattern == OMEN ? attack : child, false);
                    int delay = pattern.finishingDelay(++finishIndex);
                    if (delay == 0) {
                        if (pattern == ECLIPSE && now < deadline) {
                            next = deadline;
                            arm();
                            return;
                        }
                        stop();
                        return;
                    }
                    next = now + delay;
                }
            } else if (now >= deadline && !allowLastPulse(now)) {
                if (pattern == SALAMANDER) VSkillAuras.ember(owner, embers);
                finish(now);
                return;
            } else if (pattern == ANGEL && now >= nextHealing) {
                nextHealing = now + 5000;
                VSkillAuras.heal(owner, level);
                send(ATTACK, origin(), facing(), List.of());
            } else if (now >= next) {
                if (winding) {
                    winding = false;
                    strike(ATTACK, attack, false);
                    next = Math.max(now + 1, next - pattern.windup() + pattern.interval);
                } else if (pattern.windup() != 0) {
                    if (pattern != SOUL) prepareHit(now);
                } else {
                    pulse(now);
                }
            }
            arm();
        } catch (RuntimeException e) {
            stop();
            throw e;
        }
    }

    private boolean allowLastPulse(long now) {
        if (!pattern.sequence() || next >= deadline) return false;
        if (pattern == ELEMENTAL) return pulseCount < ELEMENTAL_AT.length && now - deadline < 3000;
        // 弩矢只允许已经接触的目标消化一次迟到的追击，不重播途中扫掠。
        if (pattern == BOLT && flight.pendingBolt()) return now - next < 250;
        return now - next < 100;
    }

    private void prepareHit(long now) {
        if (now + pattern.windup() < deadline && hit.hasTarget(pattern, origin(), facing())) {
            winding = true;
            next = now + pattern.windup();
            send(WINDUP, origin(), facing(), List.of());
        } else {
            next = now + pattern.interval;
        }
    }

    private void pulse(long now) {
        if (pattern.sequence()) {
            sequence(now);
            // Elemental Blast has four distinct child effects. Skip no child just
            // because another timer ran late. Each callback rechecks owner and map.
            while (pattern != ELEMENTAL && pattern.pulseLimit > 0 && next <= now && next < deadline) {
                if (++pulseCount >= pattern.pulseLimit) {
                    next = deadline;
                    break;
                }
                next = switch (pattern) {
                    case MAHA -> start + 120 + (pulseCount - 1) * 150L;
                    case ILLUSION -> start + ILLUSION_AT[pulseCount];
                    case SUPER_CANNON, BARREL_MONKEYS -> start + CannonBurst.at(pattern, pulseCount);
                    case POOL_MAKER -> first + pulseCount * (long) pattern.interval;
                    case NAUTILUS -> pulseCount < 7 ? first + pulseCount * 120L : start + 3420 + (pulseCount - 7) * 100L;
                    default -> now + pattern.interval;
                };
            }
            if (next >= deadline) awardElements();
            return;
        }
        if (pattern == PRAYER) {
            VSkillAuras.pray(owner, level, true);
            send(ATTACK, origin(), facing(), List.of());
            next = now + pattern.interval;
            return;
        }
        if (pattern == ANGEL) {
            if (owner.getSummonByKey(Bishop.BAHAMUT) != null) {
                stop();
                return;
            }
            strike(ATTACK, child, false);
            next = now + pattern.interval;
            return;
        }
        if (pattern == SALAMANDER) {
            var result = strike(ATTACK, attack, false);
            if (result.isEmpty()) {
                next = deadline;
            } else {
                embers = Math.min(15 + level, embers + 1);
                bounce = result.getFirst();
                next = ++pulseCount >= 12 ? deadline : now + pattern.interval;
            }
            return;
        }
        if (pattern == TRIGGER) {
            var result = strike(ATTACK, pulseCount == 0 ? attack : child, false);
            if (!result.isEmpty()) {
                bounce = result.getFirst();
                rebounds++;
            }
            pulseCount++;
            next = pulseCount == 7 ? deadline : now + (result.size() == 1 ? 240 : 180);
            if (pulseCount == 7) deadline = Math.min(deadline, now + 600);
            return;
        }
        if (pattern == DIVINE && now - first >= lightSpent * 1000L) {
            if (!LIGHT.consume(cid, now)) {
                stop();
                return;
            }
            lightSpent++;
        }
        if ((pattern == TEMPEST || pattern == DIVINE && pulseCount > 0) && !pay()) {
            stop();
            return;
        }
        // 282 圣十字先显示普通十字，过渡 prepare2 时暂停命中，之后切换大十字。
        long elapsed = now - first;
        boolean large = pattern == CROSS && elapsed >= 1080 + 480;
        if (pattern == CROSS && elapsed >= 1080 && !large) {
            next = first + 1080 + 480;
            return;
        }
        strike(ATTACK, attack, large);
        pulseCount++;
        next = pattern.pulseLimit > 0 && pulseCount >= pattern.pulseLimit
                ? deadline : now + (large ? 60 : pattern.interval);
    }

    private final VSkillPoison.Effects poisonEffects = new VSkillPoison.Effects() {
        @Override
        public boolean burst(org.gms.server.life.Monster mob, int stacks) {
            if (!live()) return false;
            Point point = new Point(mob.getPosition());
            hit.poisonTarget(mob);
            var landed = hit.apply(pattern, child, STAGE, point, left, false, stacks, VSkillCast.this::live);
            if (landed.isEmpty() || !live()) return false;
            send(STAGE, point, left, landed);
            return true;
        }

        @Override
        public void spread(Point point, List<Point> positions, boolean crystal) {
            if (live()) send(crystal ? 8 : 7, point, left, positions);
        }
    };

    private static final int[] ELEMENTAL_AT = {0, 660, 1230, 2070};
    private static final int[] ILLUSION_AT = {1320, 1470, 1590, 1710, 1800, 1950, 2070, 2190, 2280, 2430,
            2550, 2670, 2790, 2820, 2880, 2940, 3000};

    /** 282 子攻击的 multiAttackInfo 是增量表。使用绝对时刻，避免几十段连击累积调度误差。 */
    private void sequence(long now) {
        long at = now - next < 100 ? next : now;
        if (pattern == CHAIN) {
            if (pulseCount++ == 0) {
                var landed = hit.apply(pattern, attack, ATTACK, anchor, left, false, 0, this::live);
                if (landed.isEmpty() || !live()) {
                    stop();
                    return;
                }
                send(ATTACK, anchor, left, landed);
                for (var target : hit.infected()) poison.infect(target, at);
                send(7, anchor, left, landed);
            }
            if (!poison.update(at, poisonEffects)) {
                stop();
                return;
            }
            next = at + pattern.interval;
            return;
        }
        if (pattern == ELEMENTAL) {
            var phase = pulseCount == 0 ? ATTACK : STAGE + pulseCount - 1;
            var points = hit.apply(pattern, elements[pulseCount], phase, anchor, left, false, 0, this::live);
            if (live()) {
                send(phase, anchor, left, points);
                if (!points.isEmpty()) {
                    elementalHits++;
                    zodiacWave(owner, ELEMENTAL.id, pulseCount);
                }
            }
            next = ++pulseCount >= ELEMENTAL_AT.length ? deadline : start + ELEMENTAL_AT[pulseCount];
            return;
        }
        if (serpent != null) serpent.update(now);
        boolean follows = pattern == COSMOS || pattern == SERPENT || pattern == POOL_MAKER;
        boolean direction = follows ? owner.isFacingLeft() : left;
        Point center = follows ? new Point(owner.getPosition()) : anchor;
        boolean change = false;
        int bounds = ATTACK;
        if (flight != null) {
            if (pattern == TORNADO && !secondStage) {
                // 首段与旋风判定分离。主攻击用施放锚点，子攻击用离地 185px 的飞行器。
                sequenceHit(ATTACK, anchor, left, attack, false);
                if (!live()) {
                    stop();
                    return;
                }
                secondStage = change = true;
            }
            if (pattern == SPEAR && flight.done()) bounds = EXTEND;
            if (flight.advance(at, owner.getPosition())) secondStage = change = true;
            center = flight.position();
        } else if (!secondStage && (pattern == ILLUSION && pulseCount >= 12 || pattern == NAUTILUS && pulseCount >= 7
                || CannonBurst.secondary(pattern, pulseCount))) {
            secondStage = change = true;
        }
        if (change) send(STAGE, center, direction, List.of());
        // 083 Char::LADDER/ROPE，低位是朝向。悬挂时跳过本轮，不能在落地后补发。
        int stance = owner.getStance() & ~1;
        boolean hanging = pattern == POOL_MAKER && (stance == 14 || stance == 16);
        boolean landed = !hanging && sequenceHit(secondStage ? STAGE : bounds, center, direction,
                secondStage && child != null ? child : attack, change);
        pulseCount++;
        if (pattern == BOLT) {
            next = Math.min(deadline, flight.nextBolt());
        } else if (flight != null) {
            if (flight.done() && pattern != SPEAR) {
                stop();
                return;
            }
            if (pattern == SPHERE && hit.struckBoss()) flight.slowed(at);
            next = flight.next(at);
        } else if (pattern.pulseLimit > 0 && pulseCount >= pattern.pulseLimit) {
            next = deadline;
        } else if (pattern == MAHA) {
            next = start + 120 + (pulseCount - 1) * 150L;
        } else if (pattern == POOL_MAKER) {
            next = first + pulseCount * (long) pattern.interval;
        } else if (pattern.cannonBurst()) {
            next = start + CannonBurst.at(pattern, pulseCount);
        } else if (pattern == ILLUSION) {
            next = start + ILLUSION_AT[pulseCount];
        } else if (pattern == NAUTILUS) {
            next = pulseCount < 7 ? first + pulseCount * 120L : start + 3420 + (pulseCount - 7) * 100L;
        } else {
            if (serpent != null && landed && serpent.consume(now, hit.struckBoss(), hit.killedNormal())) {
                stop();
                return;
            }
            next = at + pattern.interval;
        }
    }

    private boolean sequenceHit(int bounds, Point center, boolean direction, StatEffect effect, boolean changed) {
        var targets = hit.apply(pattern, effect, bounds, center, direction, false, 0, this::live);
        // 旁观者可能错过起手和空转阶包，每次二阶段命中都携带阶段。空包只更新位置和形态。
        boolean moving = pattern == SPHERE || pattern == ORBITAL || pattern == SHURIKEN || pattern == CANNON_BALL;
        if (live() && (!targets.isEmpty() || moving && !changed)) {
            send(bounds == STAGE ? STAGE : ATTACK, center, direction, targets);
        }
        return !targets.isEmpty();
    }

    private List<Point> strike(int phase, StatEffect effect, boolean big) {
        Point center = (pattern == TRIGGER || pattern == SALAMANDER) && bounce != null ? bounce : origin();
        boolean direction = facing();
        var targets = hit.apply(pattern, effect, phase, center, direction, big, embers, this::live);
        if (live() && (!targets.isEmpty() || phase == OPEN)) {
            send(phase, center, direction, targets);
            if (pattern == INFERNO && !targets.isEmpty()) ownerAttacked(owner, pattern.id);
        }
        return targets;
    }

    /** 正常结束或最后一帧因拥塞被跳过，都只兑现真正命中的元素，不补发攻击。 */
    private void awardElements() {
        if (pattern != ELEMENTAL || elementalHits == 0 || !live() || impaired()) return;
        VSkillAuras.elemental(owner, elementalHits);
        elementalHits = 0;
    }

    private void finish(long now) {
        if (finishing || stopped.get()) return;
        awardElements();
        if (pattern.finishingDelay(0) == 0) {
            if (pattern.cannonBurst() || pattern == ICBM || pattern == POOL_MAKER) {
                send(FINISH, anchor, left, List.of());
            }
            stop();
            return;
        }
        finishing = true;
        cooldown(now);
        deadline = now + pattern.finishDuration();
        if (pattern == ECLIPSE) {
            invincibleUntil = now + 3000;
            deadline = invincibleUntil;
        }
        next = now + pattern.finishingDelay(0);
        send(FINISH, origin(), facing(), List.of());
        arm();
    }

    private Point origin() {
        return pattern.fixed() ? anchor : new Point(owner.getPosition());
    }

    private boolean facing() {
        return pattern.fixed() ? left : owner.isFacingLeft();
    }

    /** 原 SKILL_EFFECT 的前十二字节不变。扩展尾只由上述白名单写出。 */
    private void send(int phase, Point point, boolean direction, List<Point> targets) {
        var packet = OutPacket.create(SendOpcode.SKILL_EFFECT);
        packet.writeInt(cid);
        packet.writeInt(pattern.id);
        packet.writeByte(level);
        packet.writeByte(phase);
        packet.writeByte(4);
        packet.writeByte(direction ? 1 : 0);
        packet.writePos(point);
        packet.writeInt(Math.clamp(deadline - clock.getAsLong(), 0, Integer.MAX_VALUE));
        packet.writeByte(targets.size());
        for (var target : targets) packet.writePos(target);
        field.broadcastMessage(owner, packet, true);
    }
}
