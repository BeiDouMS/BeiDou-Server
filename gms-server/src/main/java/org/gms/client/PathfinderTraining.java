package org.gms.client;

import java.util.List;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;

/** 282 古迹猎人四本技能书在 083 的学习条件。不按技能尾号推断隐藏、固定或超级技能。 */
public final class PathfinderTraining {
    private PathfinderTraining() {}

    public static final int CARDINAL_DELUGE = 3011004;
    public static final int BOW = 1592000;
    public static final int RELIC = 1353700;

    /** 与职业选择页同一组可见技能。必须已生成效果等级，不能只凭技能号或地图开放。 */
    public static boolean ready(IntUnaryOperator maxLevel, IntPredicate hasGear) {
        return maxLevel.applyAsInt(CARDINAL_DELUGE) == 20 && maxLevel.applyAsInt(3300002) == 10
                && maxLevel.applyAsInt(3311002) == 20 && maxLevel.applyAsInt(3320002) == 20
                && hasGear.test(BOW) && hasGear.test(RELIC);
    }

    static final List<Integer> FIXED = List.of(3010001, 3300000, 3300001, 3310000, 3320000, 3320001, 3321042);
    static final List<Integer> FOURTH = List.of(3320002, 3320008, 3320009, 3320010, 3320011,
            3321012, 3321014, 3321022, 3321023, 3321024);
    static final List<Integer> ACTIVE = List.of(3321034, 3321035, 3321041);

    public static boolean ordinary(int skill) {
        return switch (skill) {
            case 3010002, 3010003, CARDINAL_DELUGE, 3011005,
                    3300002, 3300005, 3300006, 3300007, 3300011, 3301003, 3301008, 3301013,
                    3310001, 3310004, 3310005, 3310006, 3310008, 3311002, 3311009, 3311010, 3311012 -> true;
            default -> FOURTH.contains(skill);
        };
    }

    static int unlockLevel(int id) {
        return switch (id) {
            case 3321034 -> 140;
            case 3321035 -> 160;
            case 3321041 -> 190;
            default -> 0;
        };
    }

    private record Requirement(int skill, int source, int rank) {}

    private static final List<Requirement> REQUIREMENTS = List.of(
            new Requirement(3300002, CARDINAL_DELUGE, 20),
            new Requirement(3300011, 3300006, 5),
            new Requirement(3300005, 3300002, 5),
            new Requirement(3310001, 3301003, 20),
            new Requirement(3310004, 3310001, 5),
            new Requirement(3320002, 3300002, 10),
            new Requirement(3320002, 3310001, 10),
            new Requirement(3320002, 3311002, 20),
            new Requirement(3320008, 3311002, 20),
            new Requirement(3320010, 3300006, 10));

    /** 检查扣除原点数后的前置，不把装备、增益或核心加成写回学习等级。 */
    public static boolean canSpend(int from, int to, IntUnaryOperator learned) {
        if (!ordinary(to) || from != 0 && !ordinary(from)) return false;
        for (var req : REQUIREMENTS) {
            if (to != req.skill && (from != req.source || learned.applyAsInt(req.skill) == 0)) continue;
            int after = learned.applyAsInt(req.source) - (from == req.source ? 1 : 0);
            if (after < req.rank) return false;
        }
        return true;
    }
}
