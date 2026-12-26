package org.gms.server;

import static org.gms.server.VSkillPattern.BARREL_MONKEYS;
import static org.gms.server.VSkillPattern.SUPER_CANNON;

/** 282 的 multiAttackInfo.attackTime 为增量毫秒。仅展开一次，卡顿时也从同一张绝对时间表跳到下一段。 */
final class CannonBurst {
    private static final int[] CANNON = expand(120, 1, 30, 12, 1920, 1, 30, 9, 60, 3,
            1020, 1, 60, 5, 30, 14, 60, 10, 30, 12, 30, 52);
    private static final int[] MONKEY = expand(1500, 1, 60, 2, 360, 1, 60, 2, 60, 22);

    private CannonBurst() {}

    private static int[] expand(int... delayAndCount) {
        int size = 0;
        for (int i = 1; i < delayAndCount.length; i += 2) size += delayAndCount[i];
        int[] result = new int[size];
        int at = 0, index = 0;
        for (int i = 0; i < delayAndCount.length; i += 2) {
            for (int j = 0; j < delayAndCount[i + 1]; ++j) {
                at += delayAndCount[i];
                result[index++] = at;
            }
        }
        return result;
    }

    static int at(VSkillPattern pattern, int index) {
        return (pattern == SUPER_CANNON ? CANNON : MONKEY)[index];
    }

    static boolean secondary(VSkillPattern pattern, int index) {
        return pattern == SUPER_CANNON && index >= 68 || pattern == BARREL_MONKEYS && index >= 6;
    }

    // common.ndTime 只覆盖施法动作，末尾的散射仍可命中，但不延长无敌期。
    static int protectedMillis(VSkillPattern pattern) {
        return pattern == SUPER_CANNON ? 6760 : 3010;
    }

    static int ignoreDefense(VSkillPattern pattern, int level) {
        if (pattern == SUPER_CANNON) return (level >= 10 ? 20 : 0) + (level >= 30 ? 30 : 0);
        if (pattern == BARREL_MONKEYS) return 60 + (level >= 10 ? 10 : 0)
                + (level >= 20 ? 10 : 0) + (level >= 30 ? 20 : 0);
        return 0;
    }

    static int bossDamage(VSkillPattern pattern, int level) {
        if (pattern == SUPER_CANNON) return (level >= 20 ? 20 : 0) + (level >= 30 ? 30 : 0);
        if (pattern == BARREL_MONKEYS) return 40 + (level >= 10 ? 10 : 0) + (level >= 20 ? 10 : 0);
        return 0;
    }
}
