package org.gms.client;

import org.gms.client.inventory.InventoryType;
import org.gms.constants.inventory.ItemConstants;

/** 083 的 3011004 只用普通远程攻击包，模板决定命中上限和消耗。 */
public final class PathfinderSkillUse {
    private PathfinderSkillUse() {}

    public static int cardinalLevel(Character player, Skill template, boolean ranged, boolean magic,
                                    int targets, int lines) {
        if (!ranged || magic || template == null || template.getId() != PathfinderTraining.CARDINAL_DELUGE
                || !Job.isPathfinder(player.getJob().getId())) return 0;
        int rank = player.learnedSkillRank(template.getId());
        if (rank <= 0 || rank > template.getMaxLevel()) return 0;
        long expires = player.getSkillExpiration(template);
        if (expires > 0 && expires <= System.currentTimeMillis()) return 0;
        var worn = player.getInventory(InventoryType.EQUIPPED);
        var bow = worn.getItem((short) -11);
        var relic = worn.getItem((short) -10);
        if (bow == null || !ItemConstants.isAncientBow(bow.getItemId())
                || relic == null || !ItemConstants.isPathfinderRelic(relic.getItemId())) return 0;
        var effect = template.getEffect(rank);
        if (effect == null || targets > effect.getMobCount(player) || lines > effect.getAttackCount(player)
                || targets > 0 && lines == 0 || !effect.canPayVSkillCost(player)) return 0;
        return rank;
    }
}
