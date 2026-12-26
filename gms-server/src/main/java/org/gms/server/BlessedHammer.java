package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Disease;
import org.gms.client.Job;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.VSkillUse;
import org.gms.client.inventory.InventoryType;
import org.gms.client.status.MonsterStatus;
import org.gms.config.DamageLinesConfig;
import org.gms.server.life.Monster;
import org.gms.server.maps.MapleMap;
import org.gms.service.VCoreEvents;
import org.gms.util.PacketCreator;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * 282 Paladin 的主动祝福之锤。052 是已学技能、消耗和冷却来源，053 提供实际攻击参数。
 * 083 没有原版 ElementalCharge 状态，本类仅处理主动形态。
 */
public final class BlessedHammer {
    private static final int SOURCE = 400011052;
    private static final int ACTIVE = 400011053;
    private static final ConcurrentHashMap<Integer, BlessedHammer> CASTS = new ConcurrentHashMap<>();

    private final Character owner;
    private final MapleMap field;
    private final StatEffect attack;
    private final int level;
    private final LongSupplier clock;
    private final long end;
    private volatile ScheduledFuture<?> task;
    private boolean announced;

    private BlessedHammer(Character owner, StatEffect attack, int level, LongSupplier clock) {
        this.owner = owner;
        this.field = owner.getMap();
        this.attack = attack;
        this.level = level;
        this.clock = clock;
        this.end = clock.getAsLong() + attack.getDuration();
    }

    public static boolean handles(int id) {
        return id == SOURCE || id == ACTIVE;
    }

    public static void use(Character owner, int skillId, long now) {
        if (skillId != SOURCE) {
            owner.sendPacket(PacketCreator.enableActions());
            return;
        }
        use(owner, now, () -> TimeUnit.NANOSECONDS.toMillis(System.nanoTime()));
    }

    static void use(Character owner, long now, LongSupplier clock) {
        BlessedHammer prior = CASTS.get(owner.getId());
        if (prior != null) {
            if (prior.owner == owner) {
                prior.stop();
                owner.sendPacket(PacketCreator.enableActions());
            } else {
                // 旧连接的迟到消息不能结束新角色实例的技能。
                reject(owner);
            }
            return;
        }

        Skill source = SkillFactory.getSkill(SOURCE);
        Skill form = SkillFactory.getSkill(ACTIVE);
        int level = VSkillUse.level(owner, source);
        if (owner.getJob() != Job.PALADIN || level <= 0 || form == null || level > form.getMaxLevel()
                || owner.skillIsCooling(SOURCE)) {
            reject(owner);
            return;
        }
        StatEffect cost = source.getEffect(level);
        StatEffect attack = form.getEffect(level);
        // 模板不完整时停止。不可由客户端传入段数、目标、起点或伤害。
        if (!attack.hasBoundingBox() || attack.attackDelayMillis() < 1800
                || attack.getDuration() <= 0 || attack.getDuration() > 30000
                || attack.getAttackCount() != 4 || attack.getMobCount() != 8
                || attack.getDamage() <= 0 || cost.getMpCon() <= 0 || cost.getCooldown() <= 0) {
            reject(owner);
            return;
        }
        var cast = new BlessedHammer(owner, attack, level, clock);
        if (CASTS.putIfAbsent(owner.getId(), cast) != null) {
            owner.sendPacket(PacketCreator.enableActions());
            return;
        }
        cast.start(cost, now);
    }

    private static void reject(Character owner) {
        owner.sendPacket(PacketCreator.skillCancel(owner, SOURCE));
        owner.sendPacket(PacketCreator.enableActions());
    }

    private boolean compatibleWeapon() {
        var weapon = owner.getInventory(InventoryType.EQUIPPED).getItem((short) -11);
        return weapon != null && switch (weapon.getItemId() / 10000) {
            case 130, 132, 140, 142 -> true;
            default -> false;
        };
    }

    private boolean valid() {
        return CASTS.get(owner.getId()) == this && field != null && owner.getMap() == field
                && owner.isLoggedInWorld() && !owner.isChangingMaps() && owner.isAlive()
                && owner.getJob() == Job.PALADIN && compatibleWeapon() && owner.getSkillLevel(SOURCE) >= level
                && field.getCharacterById(owner.getId()) == owner && !field.isOwnershipRestricted(owner);
    }

    private synchronized void start(StatEffect cost, long now) {
        boolean ready = false;
        try {
            if (!valid() || owner.hasDisease(Disease.SEAL) || owner.hasDisease(Disease.STUN)
                    || owner.skillIsCooling(SOURCE) || !cost.canPayVSkillCost(owner) || !cost.applyTo(owner)) {
                return;
            }
            owner.sendPacket(PacketCreator.skillCooldown(SOURCE, cost.getCooldown()));
            owner.addCooldown(SOURCE, now, TimeUnit.SECONDS.toMillis(cost.getCooldown()));
            if (!valid()) {
                return;
            }
            announced = true;
            field.broadcastMessage(owner, PacketCreator.skillEffect(owner, SOURCE, level, (byte) 0,
                    4, (byte) (owner.isFacingLeft() ? 1 : 0)), true);
            VCoreEvents.skill(owner);
            scheduleNext();
            ready = true;
        } finally {
            if (!ready) {
                stop();
            }
        }
    }

    /** 切图、死亡、离线和重复按键只停止攻击，原冷却由角色系统保存。 */
    public static void leave(Character owner) {
        if (owner == null) {
            return;
        }
        var active = CASTS.get(owner.getId());
        if (active != null && active.owner == owner) {
            active.stop();
        }
    }

    private synchronized void stop() {
        if (!CASTS.remove(owner.getId(), this)) {
            return;
        }
        if (task != null) {
            task.cancel(false);
        }
        if (announced) {
            field.broadcastMessage(owner, PacketCreator.skillCancel(owner, SOURCE), true);
        } else {
            reject(owner);
        }
    }

    private synchronized void scheduleNext() {
        long remaining = end - clock.getAsLong();
        if (remaining <= 0 || !valid()) {
            stop();
            return;
        }
        task = TimerManager.getInstance().schedule(this::pulse, Math.min(remaining, attack.attackDelayMillis()));
    }

    private void pulse() {
        try {
            if (clock.getAsLong() >= end || !valid()) {
                stop();
                return;
            }
            hit();
            scheduleNext();
        } catch (RuntimeException e) {
            stop();
            throw e;
        }
    }

    private void hit() {
        Point origin = new Point(owner.getPosition());
        Rectangle range = attack.calculateBoundingBox(origin, owner.isFacingLeft());
        var targets = field.getMonsters().stream()
                .filter(Monster.class::isInstance).map(Monster.class::cast)
                .filter(m -> m.isAlive() && !m.isFake() && !m.getStats().isFriendly()
                        && m.getPosition() != null && range.contains(m.getPosition()))
                .sorted(Comparator.comparingDouble(m -> origin.distanceSq(m.getPosition())))
                .limit(attack.getMobCount()).toList();
        if (targets.isEmpty()) {
            return;
        }
        int base = owner.calculateMaxBaseDamage(owner.getTotalWatk());
        long cap = Math.max(0L, owner.computeEffectiveDamageCap());
        if (base <= 0 || cap == 0) {
            return;
        }
        var landed = new LinkedHashMap<Integer, Integer>();
        for (Monster mob : targets) {
            // 282 明确免反伤，物理免疫仍生效。
            if (mob.isBuffed(MonsterStatus.WEAPON_IMMUNITY)) {
                continue;
            }
            long raw = (long) base * attack.getDamage() / 100 - Math.max(0, mob.getStats().getPDDamage());
            long damage = Math.min(cap, DamageLinesConfig.clampDamage(Math.max(1L, raw)));
            for (int line = 0; line < attack.getAttackCount(); line++) {
                if (!valid() || clock.getAsLong() >= end) {
                    return;
                }
                if (!mob.isAlive() || field.getMonsterByOid(mob.getObjectId()) != mob) {
                    break;
                }
                var receipt = field.hitMonster(owner, mob, damage);
                if (receipt.damage() <= 0) break;
                owner.dptOnDamage(ACTIVE, receipt.damage());
                field.broadcastMessage(PacketCreator.damageMonster(mob.getObjectId(), damage, owner.getDamageSkin()));
                landed.merge(mob.getObjectId(), 1, Integer::sum);
                if (receipt.killed()) break;
            }
        }
        if (!landed.isEmpty() && valid()) {
            VCoreEvents.attack(owner, landed);
        }
    }
}
