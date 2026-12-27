package org.gms.client;

import java.awt.Point;
import java.util.List;
import java.util.Set;
import org.gms.client.inventory.InventoryType;
import org.gms.constants.inventory.ItemConstants;

/** 双弩技能分别走普通远程和非攻击施放包，学习等级、消耗均以服务端为准。 */
public final class MercedesSkillUse {
    private MercedesSkillUse() {}

    static boolean inRange(int skill, Point caster, boolean left, List<Point> points) {
        if (!MercedesTraining.ranged(skill)) return false;
        boolean piercing = skill == MercedesTraining.CROSS_PIERCING;
        for (Point point : points) {
            long x = left ? (long) caster.x - point.x : (long) point.x - caster.x;
            long y = (long) point.y - caster.y;
            if (x < 0 || x > 400 || y < (piercing ? -50 : -75) || y > (piercing ? 50 : 30)) return false;
        }
        // 穿透箭只受前方射程限制。双射以首目标为中心，083 的 OID 映射没有发射顺序。
        return piercing || points.isEmpty() || points.stream().anyMatch(center -> points.stream().allMatch(point ->
                Math.abs(point.x - center.x) <= 120 && point.y - center.y >= -75 && point.y - center.y <= 30));
    }

    public static boolean validTargets(int skill, Character player, boolean left, Set<Integer> ids) {
        var map = player.getMap();
        var targets = new java.util.ArrayList<Point>(ids.size());
        for (int id : ids) {
            var target = map.getMonsterByOid(id);
            if (target != null) targets.add(target.getPosition());
        }
        return inRange(skill, player.getPosition(), left, targets);
    }

    private static int learnedLevel(Character player, Skill template) {
        int job = player.getJob().getId();
        if (!Job.isMercedes(job) || job < template.getId() / 10000 || player.isChangingMaps()
                || player.hasDisease(Disease.SEAL) || player.hasDisease(Disease.STUN)) return 0;
        int rank = player.learnedSkillRank(template.getId());
        if (rank <= 0 || rank > template.getMaxLevel()) return 0;
        long expires = player.getSkillExpiration(template);
        return expires > 0 && expires <= System.currentTimeMillis() ? 0 : rank;
    }

    public static int jumpLevel(Character player, Skill template) {
        if (template == null || template.getId() != MercedesTraining.SPIRIT_JUMP
                || player.hasDisease(Disease.WEAKEN)) return 0;
        int rank = learnedLevel(player, template);
        if (rank == 0) return 0;
        var effect = template.getEffect(rank);
        return effect != null && effect.getX() > 0 && effect.getY() > 0 ? rank : 0;
    }

    public static int attackLevel(Character player, Skill template, boolean ranged, boolean magic,
                                  int targets, int lines) {
        if (!ranged || magic || template == null || !MercedesTraining.ranged(template.getId())) return 0;
        int rank = learnedLevel(player, template);
        if (rank == 0) return 0;
        var worn = player.getInventory(InventoryType.EQUIPPED);
        var bow = worn.getItem((short) -11);
        var arrow = worn.getItem((short) -10);
        if (bow == null || !ItemConstants.isDualBowgun(bow.getItemId())
                || arrow == null || !ItemConstants.isMagicArrow(arrow.getItemId())) return 0;
        var effect = template.getEffect(rank);
        if (effect == null || effect.getBulletConsume() != 0 || targets < 0 || lines < 0
                || targets > effect.getMobCount(player) || lines > effect.getAttackCount(player)
                || targets > 0 && lines == 0 || !effect.canPayVSkillCost(player)) return 0;
        return rank;
    }
}
