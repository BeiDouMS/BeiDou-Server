package org.gms.combat.provider;

import org.gms.client.CannoneerSkillUse;
import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.combat.stat.CombatStatModifier;
import org.gms.combat.stat.CombatStatSource;
import org.gms.combat.stat.CombatStatType;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;

import static org.gms.combat.stat.CombatStatType.*;

/** 火炮手全局被动。技能专用暴击、段数和 5321054 的单段修正不进全局面板。 */
final class CannoneerStatProvider implements CombatStatProvider {
    @Override
    public List<CombatStatModifier> provide(Character chr) {
        if (chr == null || chr.getJob() == null) return List.of();
        int job = chr.getJob().getId();
        if (!Job.isCannoneer(job) || job < 530) return List.of();
        return passives(job, job >= 531 && CannoneerSkillUse.equipped(chr), chr::getSkillLevel);
    }

    // 282 的 pdR 表示独立最终伤害来源，按技能分别提交给 CombatStatResolver 连乘。
    static List<CombatStatModifier> passives(int job, boolean cannon, IntUnaryOperator rank) {
        if (!Job.isCannoneer(job) || job < 530) return List.of();
        List<CombatStatModifier> out = new ArrayList<>();
        int critical = Math.min(5, rank.applyAsInt(5300004));
        if (critical > 0) {
            add(out, 5300004, CRIT_RATE, 5 + 3 * critical);
            add(out, 5300004, CRIT_DAM, critical);
        }
        if (job < 531) return out;
        int slumber = Math.min(15, rank.applyAsInt(5311004));
        if (slumber > 0) {
            // 沉睡的开关只控制缓速，三项被动学会即生效。
            add(out, 5311004, FINAL_DAM_R, 3 + slumber / 2);
            add(out, 5311004, CRIT_RATE, 20);
            add(out, 5311004, CRIT_DAM, slumber);
        }
        int monkey = Math.min(10, rank.applyAsInt(5311010));
        if (monkey > 0) add(out, 5311010, DAM_R, 20 + 2 * monkey);
        if (rank.applyAsInt(5310006) > 0) add(out, 5310006, FINAL_DAM_R, 5);
        int health = Math.min(9, rank.applyAsInt(5310007));
        if (health > 0) add(out, 5310007, ASR_R, 2 + 2 * health);
        if (cannon && rank.applyAsInt(5310009) > 0) add(out, 5310009, FINAL_DAM_R, 5);
        if (job < 532) return out;
        int mastery = Math.min(30, rank.applyAsInt(5320009));
        if (mastery > 0) {
            add(out, 5320009, FINAL_DAM_R, mastery + 2);
            if (cannon) add(out, 5320009, IGNORE_PDR, 5 + mastery / 2);
        }
        int spirit = Math.min(30, rank.applyAsInt(5320013));
        if (spirit > 0) add(out, 5320013, BOSS_DAM_R, 14 + (spirit + 1) / 2);
        return out;
    }

    private static void add(List<CombatStatModifier> out, int id, CombatStatType type, int value) {
        out.add(new CombatStatModifier(type, value, CombatStatSource.SKILL_PASSIVE, "cannoneer:" + id));
    }
}
