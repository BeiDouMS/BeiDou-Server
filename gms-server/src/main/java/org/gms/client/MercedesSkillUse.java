package org.gms.client;

import java.awt.Point;
import java.util.List;
import org.gms.client.inventory.InventoryType;
import org.gms.constants.inventory.ItemConstants;

/** 083 的 23001000 只用普通远程攻击包，模板决定命中上限和消耗。 */
public final class MercedesSkillUse {
    private MercedesSkillUse() {}

    // 282 的范围框以首目标为原点。083 的 OID 映射没有发射顺序，任一目标可作为中心。
    static boolean inRange(Point caster, boolean left, List<Point> points) {
        for (Point point : points) {
            int x = left ? caster.x - point.x : point.x - caster.x;
            int y = point.y - caster.y;
            if (x < 0 || x > 400 || y < -75 || y > 30) return false;
        }
        return points.isEmpty() || points.stream().anyMatch(center -> points.stream().allMatch(point ->
                Math.abs(point.x - center.x) <= 120 && point.y - center.y >= -75 && point.y - center.y <= 30));
    }

    public static boolean validTargets(Character player, boolean left, java.util.Set<Integer> ids) {
        var map = player.getMap();
        var targets = new java.util.ArrayList<Point>(ids.size());
        for (int id : ids) {
            var target = map.getMonsterByOid(id);
            if (target != null) targets.add(target.getPosition());
        }
        return inRange(player.getPosition(), left, targets);
    }

    public static int dualShotLevel(Character player, Skill template, boolean ranged, boolean magic,
                                    int targets, int lines) {
        if (!ranged || magic || template == null || template.getId() != MercedesTraining.SPEED_DUAL_SHOT
                || !Job.isMercedes(player.getJob().getId())) return 0;
        int rank = player.learnedSkillRank(template.getId());
        if (rank <= 0 || rank > template.getMaxLevel()) return 0;
        long expires = player.getSkillExpiration(template);
        if (expires > 0 && expires <= System.currentTimeMillis()) return 0;
        var worn = player.getInventory(InventoryType.EQUIPPED);
        var bow = worn.getItem((short) -11);
        var arrow = worn.getItem((short) -10);
        if (bow == null || !ItemConstants.isDualBowgun(bow.getItemId())
                || arrow == null || !ItemConstants.isMagicArrow(arrow.getItemId())) return 0;
        var effect = template.getEffect(rank);
        if (effect == null || targets < 0 || lines < 0 || targets > effect.getMobCount(player) || lines > effect.getAttackCount(player)
                || targets > 0 && lines == 0 || !effect.canPayVSkillCost(player)) return 0;
        return rank;
    }
}
