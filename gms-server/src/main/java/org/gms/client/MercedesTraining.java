package org.gms.client;

import java.util.List;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;

/** 282 精灵游侠四本。技能编号与技能书来自同一份 282.5 模板，2002 新手不占通用 SP。 */
public final class MercedesTraining {
    private MercedesTraining() {}

    public static final int SPEED_DUAL_SHOT = 23001000;
    public static final int SPIRIT_JUMP = 23001002;
    public static final int CROSS_PIERCING = 23101000;
    public static final int BOWGUN = 1522000;
    public static final int MAGIC_ARROW = 1352000;

    /** 两种远程技用发射数表示缺省命中段数，魔法箭不作消耗品。 */
    public static boolean ranged(int skill) {
        return skill == SPEED_DUAL_SHOT || skill == CROSS_PIERCING;
    }

    public static boolean ready(IntUnaryOperator maxLevel, IntPredicate hasGear) {
        return maxLevel.applyAsInt(SPEED_DUAL_SHOT) == 20 && maxLevel.applyAsInt(SPIRIT_JUMP) == 10
                && maxLevel.applyAsInt(CROSS_PIERCING) == 20
                && maxLevel.applyAsInt(23111000) == 20 && maxLevel.applyAsInt(23121000) == 30
                && hasGear.test(BOWGUN) && hasGear.test(MAGIC_ARROW);
    }

    static final List<Integer> FOURTH = List.of(23120009, 23120010, 23120012, 23120013,
            23121000, 23121002, 23121003, 23121004, 23121005, 23121008, 23121011);
    static final int FIXED = 23121014;
    static final List<Integer> ACTIVE = List.of(23121054, 23121052, 23121053);

    static int unlockLevel(int skill) {
        return switch (skill) {
            case 23121054 -> 140;
            case 23121052 -> 160;
            case 23121053 -> 190;
            default -> Integer.MAX_VALUE;
        };
    }

    public static boolean ordinary(int skill) {
        return switch (skill) {
            case SPEED_DUAL_SHOT, 23000001, SPIRIT_JUMP, 23000003,
                    CROSS_PIERCING, 23101001, 23100004, 23100009, 23100003, 23100005, 23100006, 23100008,
                    23111000, 23111001, 23111002, 23111003, 23111005, 23110006, 23111008, 23110004 -> true;
            default -> FOURTH.contains(skill);
        };
    }

    private record Requirement(int skill, int source, int rank) {}

    private static final List<Requirement> REQUIREMENTS = List.of(
            new Requirement(23100004, 23101001, 1),
            new Requirement(23100009, 23100005, 5),
            new Requirement(23100006, 23100005, 3),
            new Requirement(23121000, 23111000, 20),
            new Requirement(23121002, 23111001, 10),
            new Requirement(23121004, 23110004, 5),
            new Requirement(23120013, 23111000, 20),
            new Requirement(23120009, 23100005, 10),
            new Requirement(23120012, 23100006, 20));

    /** 洗点后已学技能也要保留前置。装备和核心的额外技能等级不能用于学习。 */
    public static boolean canSpend(int from, int to, IntUnaryOperator learned) {
        if (from == to || !ordinary(to) || from != 0 && !ordinary(from)) return false;
        for (var req : REQUIREMENTS) {
            if (to != req.skill && (from != req.source || learned.applyAsInt(req.skill) == 0)) continue;
            if (learned.applyAsInt(req.source) - (from == req.source ? 1 : 0) < req.rank) return false;
        }
        return true;
    }
}
