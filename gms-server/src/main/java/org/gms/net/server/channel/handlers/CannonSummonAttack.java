package org.gms.net.server.channel.handlers;

import org.gms.client.CannoneerSkillUse;
import org.gms.client.Character;
import org.gms.client.SkillFactory;
import org.gms.client.status.MonsterStatus;
import org.gms.combat.damage.DamageCalculator;
import org.gms.config.DamageLinesConfig;
import org.gms.net.packet.InPacket;
import org.gms.server.maps.FieldLimit;
import org.gms.server.maps.Summon;
import org.gms.util.PacketCreator;

import java.awt.Point;
import java.util.LinkedHashSet;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

/** 原版攻击包只携带目标。每段的物攻、倍率、上限和扣血均在服务端计算。 */
final class CannonSummonAttack {
    private CannonSummonAttack() {}

    record Rule(int interval, int left, int right, int top, int bottom, int targets) {
        boolean inside(Point anchor, Point target, byte direction) {
            int x = direction == 1 ? anchor.x - target.x : target.x - anchor.x;
            int y = target.y - anchor.y;
            return x >= left && x <= right && y >= top && y <= bottom;
        }
    }

    static Rule rule(int skill) {
        // 282 summon/attack1/info/range。磁性锚的 subTime 不是毫秒，沿用 083 一秒一次。
        return switch (skill) {
            case 5321003 -> new Rule(1000, -350, 350, -80, 0, 8);
            case 5321004 -> new Rule(1500, -220, 100, -100, 100, 8);
            case 5321052 -> new Rule(450, -650, -50, -300, 20, 10);
            case 400051038 -> new Rule(960, -550, 5, -350, 150, 3);
            default -> null;
        };
    }

    static byte apply(Character owner, Summon summon, InPacket packet, BiConsumer<Integer, Integer> report) {
        int skillId = summon.getSkill();
        Rule rule = rule(skillId);
        var map = owner.getMap();
        if (rule == null || packet.available() < 14 || map == null || summon.getOwner() != owner
                || owner.isChangingMaps() || !owner.isLoggedInWorld() || !owner.isAlive()
                || map.getMapObject(summon.getObjectId()) != summon || owner.getSummonByKey(skillId) != summon
                || map.isOwnershipRestricted(owner) || FieldLimit.SUMMON.check(map.getFieldLimit())) return 0;
        var skill = SkillFactory.getSkill(skillId);
        int level = summon.getSkillLevel();
        if (level <= 0 || CannoneerSkillUse.level(owner, skill, true) < level) return 0;
        var effect = skill.getEffect(level);
        if (effect == null || effect.getDamage() <= 0) return 0;
        int lines = effect.getAttackCount(owner);
        if (lines < 1 || lines > 15) return 0;
        packet.skip(4);
        byte direction = packet.readByte();
        int count = packet.readByte();
        packet.skip(8);
        if ((direction != 0 && direction != 1) || count < 1 || count > Math.min(rule.targets(), effect.getMobCount())
                || packet.available() != count * 26) return 0;
        var ids = new LinkedHashSet<Integer>();
        for (int i = 0; i < count; ++i) {
            if (!ids.add(packet.readInt())) return 0;
            packet.skip(22);
        }
        var anchor = new Point(summon.getPosition());
        if (!summon.isStationary() && anchor.distanceSq(owner.getPosition()) > 260L * 260) return 0;
        long now = TimeUnit.NANOSECONDS.toMillis(System.nanoTime());
        if (!summon.beginCannonAttack(now, rule.interval())) return 0;
        long cap = owner.computeEffectiveDamageCap();
        double rate = CannoneerSkillUse.damageRate(owner, skillId, effect.getDamage());
        long base = Math.round(owner.calculateMaxBaseDamage(owner.getTotalWatk()) * rate / 100.0);
        if (base < 1 || cap < 1) return 0;
        var profile = owner.getCombatStatProfile();
        long dealt = 0;
        for (int oid : ids) {
            if (owner.getMap() != map || !owner.isAlive() || owner.getSummonByKey(skillId) != summon) break;
            var mob = map.getMonsterByOid(oid);
            if (mob == null || !mob.isAlive() || mob.isFake() || mob.getStats().isFriendly()
                    || mob.getPosition() == null || !rule.inside(anchor, mob.getPosition(), direction)
                    || mob.isBuffed(MonsterStatus.WEAPON_IMMUNITY)) continue;
            long total = 0;
            long[] rolls = new long[lines];
            for (int i = 0; i < lines; i++) {
                long roll = DamageCalculator.applyServerDamage(base, profile, mob.getStats(), false, true);
                rolls[i] = Math.min(cap, DamageLinesConfig.clampDamage(roll));
                total += Math.min(Long.MAX_VALUE - total, rolls[i]);
            }
            long before = mob.getHp();
            if (total <= 0 || before <= 0 || !map.damageMonster(owner, mob, total) || mob.getHp() >= before) continue;
            for (long roll : rolls) map.broadcastMessage(PacketCreator.damageMonster(oid, roll, owner.getDamageSkin()));
            report.accept(oid, (int) Math.min(Integer.MAX_VALUE, total));
            dealt += Math.min(Long.MAX_VALUE - dealt, Math.min(total, before - mob.getHp()));
        }
        if (dealt > 0) {
            owner.addBattleStatsSummonDamage(dealt);
            owner.dptOnDamage(skillId, dealt);
        }
        return direction;
    }
}
