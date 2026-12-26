package org.gms.client;

import java.util.List;
import java.util.function.IntUnaryOperator;

/** 282 火炮手书在 083 的学习规则。子弹、隐藏效果、超级技能不能用普通 SP 或洗点券学习。 */
public final class CannoneerTraining {
    private CannoneerTraining() {}

    static final List<Integer> FOURTH = List.of(5320007, 5320008, 5320009, 5320013,
            5321000, 5321001, 5321003, 5321004, 5321005, 5321006, 5321012);

    public static boolean ordinary(int skill) {
        return switch (skill) {
            case 5010003, 5011000, 5011001, 5011002, 5011006, 5011007, 5011008,
                    5300004, 5300005, 5300008, 5300009, 5301000, 5301001, 5301003, 5301010,
                    5310006, 5310007, 5310009, 5311000, 5311004, 5311005, 5311010, 5311013, 5311016 -> true;
            default -> FOURTH.contains(skill);
        };
    }

    private record Requirement(int skill, int source, int rank) {}

    private static final List<Requirement> REQUIREMENTS = List.of(
            new Requirement(5300009, 5300005, 5),
            new Requirement(5311010, 5301001, 20),
            new Requirement(5320009, 5300005, 10),
            new Requirement(5320008, 5301003, 20),
            new Requirement(5320007, 5311005, 20));

    /** 按洗点后的真实投入核验。核心与临时增益都不能充当前置，已有后继技能也不能断链。 */
    public static boolean canSpend(int from, int to, IntUnaryOperator learned) {
        if (!ordinary(to) || (from != 0 && !ordinary(from))) return false;
        for (var req : REQUIREMENTS) {
            if (to != req.skill && (from != req.source || learned.applyAsInt(req.skill) == 0)) continue;
            int rank = learned.applyAsInt(req.source) - (from == req.source ? 1 : 0);
            if (rank < req.rank) return false;
        }
        return true;
    }
}
