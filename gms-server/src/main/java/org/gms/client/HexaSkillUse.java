package org.gms.client;

import org.gms.constants.HexaMatrixConstants;

/** 仅用于一对一六转主动技能。其他形态仍由原有技能逻辑处理。 */
public final class HexaSkillUse {
    private HexaSkillUse() {
    }

    public static boolean isActive(int id) {
        return HexaMatrixConstants.activeCoreId(id) != 0;
    }

    public static int level(Character player, Skill skill) {
        if (skill == null || !isActive(skill.getId()) || skill.getMaxLevel() <= 0) return 0;
        // Character 优先读角色技能，没有独立技能行的旧档仍从 HEXA 矩阵取等级。
        int level = player.getSkillLevel(skill.getId());
        long expiration = player.getSkillExpiration(skill);
        if (level <= 0 || expiration > 0 && expiration <= System.currentTimeMillis()) return 0;
        // 脚本按 30 级授予，部分模板只有更少的效果等级。
        return Math.min(level, skill.getMaxLevel());
    }
}
