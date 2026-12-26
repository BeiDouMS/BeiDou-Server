package org.gms.client;

import org.gms.server.StatEffect;

import java.util.List;
import java.util.function.IntUnaryOperator;

/** 282 火炮手书在 083 的学习规则。子弹、隐藏效果、超级技能不能用普通 SP 或洗点券学习。 */
public final class CannoneerTraining {
    private CannoneerTraining() {}

    static final int COMPANION = 5011007; // fixLevel=1，猴子随角色解锁，不消耗普通 SP。
    static final List<Integer> FOURTH = List.of(5320007, 5320008, 5320009, 5320013,
            5321000, 5321001, 5321003, 5321004, 5321005, 5321006, 5321012);

    public static boolean ordinary(int skill) {
        return switch (skill) {
            case 5010003, 5011000, 5011001, 5011002, 5011006, 5011008,
                    5300004, 5300005, 5300008, 5300009, 5301000, 5301001, 5301003, 5301010,
                    5310006, 5310007, 5310009, 5311000, 5311004, 5311005, 5311010, 5311013, 5311016 -> true;
            default -> FOURTH.contains(skill);
        };
    }

    // 282 枫叶祝福的 basicStatUp 属于被动。与旧版队友的勇士增益取高，不重复加成。
    static int warriorBonus(int rank, Integer external) {
        return Math.max((Math.clamp(rank, 0, 30) + 1) / 2, external == null ? 0 : external);
    }

    static boolean changesStats(int id) {
        return switch (id) {
            case 5010003, 5300004, 5300008, 5300009, 5310006, 5310007, 5310009, 5311004,
                    5311010, 5320009, 5320013, 5321005 -> true;
            default -> false;
        };
    }

    // 仅计算角色当前阶段开放的基础属性，加成不写回原始 AP 或永久血量。
    record Passives(int str, int dex, int attack, int hpPercent) {
        int withHp(int hp) {
            return (int) (hp * (100L + hpPercent) / 100);
        }
    }

    static Passives passives(int job, boolean handCannon, IntUnaryOperator rank) {
        if (!Job.isCannoneer(job)) return new Passives(0, 0, 0, 0);
        int attack = 2 * rank.applyAsInt(5010003);
        int both = job >= 530 ? 6 * rank.applyAsInt(5300008) : 0;
        int str = job >= 530 && handCannon ? 2 * rank.applyAsInt(5300009) : 0;
        int hp = 0;
        if (job >= 531) {
            attack += 4 * rank.applyAsInt(5310006);
            int boost = rank.applyAsInt(5310007);
            if (boost > 0) hp = 2 * boost + 2;
        }
        return new Passives(both + str, both, attack, hp);
    }

    /** 同一祝福占据四个状态位。只取最强的有效一层，不能按状态位或施放人数累加。 */
    static StatEffect strongerBlessing(StatEffect best, StatEffect next) {
        if (next == null || !next.isSkill()
                || (next.getSourceId() != 5301003 && next.getSourceId() != 5320008)) return best;
        if (best == null || next.getPartyStat() > best.getPartyStat()) return next;
        // 基础祝福的相邻等级可能同为 3*ceil(x/2)，此时较高等级仍多给 20 HP/MP。
        if (next.getPartyStat() == best.getPartyStat() && next.getPartyHp() > best.getPartyHp()) return next;
        return best;
    }

    static final List<Integer> ACTIVE = List.of(5321054, 5321052, 5321053);

    public static int unlockLevel(int skill) {
        return switch (skill) {
            case 5320043, 5320046, 5321054 -> 140;
            case 5320044, 5320049 -> 150;
            case 5321052 -> 160;
            case 5320047, 5320050 -> 165;
            case 5320045, 5320048 -> 180;
            case 5320051, 5321053 -> 190;
            default -> 0;
        };
    }

    // 083 没有独立的超级技能点字段。每档被动解锁一级给一次选择，已学习项从存档反推。
    static int remaining(int level, IntUnaryOperator learned) {
        int points = 0;
        for (int threshold : new int[]{140, 150, 165, 180, 190}) if (level >= threshold) ++points;
        for (int id = 5320043; id <= 5320051; ++id) if (learned.applyAsInt(id) > 0) --points;
        return Math.max(0, points);
    }

    static boolean canChoose(int id, int level, IntUnaryOperator learned) {
        return id >= 5320043 && id <= 5320051 && level >= unlockLevel(id)
                && learned.applyAsInt(id) == 0 && remaining(level, learned) > 0;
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
