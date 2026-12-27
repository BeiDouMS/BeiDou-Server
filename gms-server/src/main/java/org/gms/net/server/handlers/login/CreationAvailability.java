package org.gms.net.server.handlers.login;

import org.gms.client.MercedesTraining;
import org.gms.client.PathfinderTraining;
import org.gms.client.SkillFactory;
import org.gms.client.creator.JobType;
import org.gms.config.GameConfig;
import org.gms.server.ItemInformationProvider;

/** 只控制新建角色。位号使用 083 创建包编号，既有角色的登录、转职不依赖此表。 */
public final class CreationAvailability {
    private static final int[] CLASSIC_JOBS = {0, 1, 2, 3, 4, 5, 13, 22};

    private CreationAvailability() {}

    public static int classicMask() {
        boolean adventurers = GameConfig.getServerBoolean("enable_adventurers");
        int mask = 0;
        for (int job : CLASSIC_JOBS) {
            if (enabled(job, adventurers)) mask |= 1 << job;
        }
        return mask;
    }

    // 192 职业编号与 083 不同。例如 192 的 0 是反抗者，8 才是双刀。
    static boolean canCreate(int job, JobType type192) {
        int classic = switch (type192) {
            case null -> job;
            case KNIGHTS_OF_CYGNUS -> 0;
            case ADVENTURER -> 1;
            case ARAN -> 2;
            case EVAN -> 3;
            case DUAL_BLADE -> 4;
            case WIND_ARCHER -> 5;
            case CANNONEER -> 13;
            case PATHFINDER -> 22;
            default -> -1;
        };
        if (type192 != null && classic == -1) return true;
        return enabled(classic, GameConfig.getServerBoolean("enable_adventurers"));
    }

    private static boolean enabled(int job, boolean adventurers) {
        return switch (job) {
            case 0 -> GameConfig.getServerBoolean("enable_knights_of_cygnus");
            case 1 -> adventurers;
            case 2 -> GameConfig.getServerBoolean("enable_the_lord_of_war");
            case 3 -> GameConfig.getServerBoolean("enable_evan", true);
            case 4 -> GameConfig.getServerBoolean("enable_dual_blade", true);
            case 5 -> GameConfig.getServerBoolean("enable_mercedes", false)
                    && MercedesTraining.ready(CreationAvailability::skillLevel, CreationAvailability::starterGear);
            case 13 -> adventurers && GameConfig.getServerBoolean("enable_cannoneer", true);
            case 22 -> adventurers && GameConfig.getServerBoolean("enable_pathfinder", false)
                    && PathfinderTraining.ready(CreationAvailability::skillLevel, CreationAvailability::starterGear);
            default -> false;
        };
    }

    private static int skillLevel(int id) {
        var skill = SkillFactory.getSkill(id);
        return skill == null ? 0 : skill.getMaxLevel();
    }

    private static boolean starterGear(int id) {
        var items = ItemInformationProvider.getInstance();
        return items.itemExists(id) && items.getEquipLevelReq(id) <= 10;
    }
}
