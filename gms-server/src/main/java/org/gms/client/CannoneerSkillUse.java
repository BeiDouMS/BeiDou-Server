package org.gms.client;

import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.constants.inventory.ItemConstants;
import org.gms.server.StatEffect;

/** 火炮手独立技能书。沿用本服 V 核心和 HEXA 的实际已学等级，不按技能编号推断已解锁。 */
public final class CannoneerSkillUse {
    private CannoneerSkillUse() {}

    public static boolean isBook(int id) {
        return id >= 5010000 && id < 5330000 && Job.isCannoneer(id / 10000);
    }

    public static boolean handles(int id) {
        return switch (id) {
            // VCoreCatalog 532 的四项和快速转职脚本明确授予的两项。
            case 400051008, 400051024, 400051038, 400051074, 5341500, 5341502 -> true;
            // 衍生段也需走专用加载与拦截，不能按通用技能单独施放。
            case 400051039, 5341501, 5341503 -> true;
            default -> isBook(id);
        };
    }

    /** 282 手炮有多项隐藏追击，不能仅凭末四位或有伤害字段就允许直接施放。 */
    public static boolean ranged(int id) {
        return switch (id) {
            case 5011000, 5011001, 5011002, 5011008, 5301000, 5301001, 5301010,
                    5311000, 5311010, 5311013, 5321000, 5321001, 5321012 -> true;
            default -> false;
        };
    }

    public static boolean summon(int id) {
        return id == 5321003 || id == 5321004 || id == 5321052 || id == 400051038;
    }

    private static boolean active(int id) {
        return switch (id) {
            case 5011006, 5301003, 5311004, 5311005, 5311016, 5320007, 5320008,
                    5321005, 5321006, 5321053, 5321054,
                    400051008, 400051024, 400051074, 5341500, 5341502 -> true;
            default -> ranged(id) || summon(id);
        };
    }

    public static int lines(Character player, int id, int base) {
        if (player == null || !ranged(id) && id != 5321004 || player.getJob() != Job.CANNONEER4) return base;
        int extra = switch (id) {
            case 5321004 -> 5320045;
            case 5321000 -> 5320048;
            case 5321012 -> 5320051;
            default -> 0;
        };
        int count = base + (extra > 0 && player.getSkillLevel(extra) > 0 ? 1 : 0);
        if (ranged(id) && player.getSkillLevel(5321054) > 0) count *= 3;
        return Math.min(count, 15);
    }

    /** 加强伤害 damR 对应客户端的技能倍率加法。散弹再对单段最终伤害扣减 45%。 */
    public static double damageRate(Character player, int id, int base) {
        int extra = switch (id) {
            case 5321004 -> 5320043;
            case 5321000 -> 5320046;
            case 5321012 -> 5320049;
            default -> 0;
        };
        if (player.getJob() != Job.CANNONEER4) return base;
        double rate = base + (extra > 0 && player.getSkillLevel(extra) > 0 ? 20 : 0);
        return ranged(id) && player.getSkillLevel(5321054) > 0 ? rate * 0.55 : rate;
    }

    /** 只检查真实主手，外观武器、弹药、背包中的手炮都不代替 -11。 */
    public static boolean equipped(Character player) {
        Item main = player.getInventory(InventoryType.EQUIPPED).getItem((short) -11);
        return main != null && ItemConstants.isHandCannon(main.getItemId());
    }

    public static int level(Character player, Skill skill, boolean attack) {
        if (skill == null || skill.getMaxLevel() <= 0 || !handles(skill.getId())) return 0;
        int id = skill.getId();
        int job = player.getJob().getId();
        int required = isBook(id) ? id / 10000 : 532;
        if (!Job.isCannoneer(job) || job < required || !active(id)) return 0;
        if ((attack || ranged(id) || id == 5321052 || !isBook(id)) && !equipped(player)) return 0;
        long expiration = player.getSkillExpiration(skill);
        if (expiration > 0 && expiration <= System.currentTimeMillis()) return 0;
        if (isBook(id)) return Math.clamp(player.getSkillLevel(id), 0, skill.getMaxLevel());
        if (VSkillUse.isFifthJob(id)) return VSkillUse.level(player, skill);
        return HexaSkillUse.level(player, skill);
    }

    /** 在广播和冷却之前核对资源。真正结算时再执行原有 applyTo 扣费。 */
    public static int attackLevel(Character player, Skill skill, boolean magic) {
        if (magic || skill == null || !ranged(skill.getId())) return 0;
        int level = level(player, skill, true);
        if (level <= 0 || player.skillIsCooling(skill.getId())) return 0;
        StatEffect effect = skill.getEffect(level);
        return effect != null && effect.canPayVSkillCost(player) ? level : 0;
    }
}
