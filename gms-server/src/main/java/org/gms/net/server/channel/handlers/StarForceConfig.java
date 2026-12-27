/*
 * StarForceConfig — 星之力（Star Force）高版本官方公式配置中心（BWiki 口径）。
 *
 * 全部数值集中在本类，StarForceHandler / EnhanceHandler 不硬编码概率与费用。
 * 下标约定：星级 n 的成功率/破坏率/费用取「从 n 星升到 n+1 星」的 n（n=0..24）。
 * 概率单位统一为千分比（0..1000），费用单位为金币（Meso）。
 */
package org.gms.net.server.channel.handlers;

/**
 * 星之力高版本官方表（BWiki）。
 */
public final class StarForceConfig {

    private StarForceConfig() {
        // 纯配置类，禁止实例化。
    }

    /** 千分比随机上界。 */
    public static final int RATE_SCALE = 1000;
    /** 星之力星级上限（s9 Equip.starForce 值域 0..25）。 */
    public static final int MAX_STAR = 25;
    /** 星之力破坏后重置星级（保留潜能/火花/砸卷，不直接删装备）。 */
    public static final int DESTROY_RESET_STAR = 12;
    /** 连续降星触发必成功 Chance Time 的次数阈值（持久化于 Equip.sfBonusStreak）。 */
    public static final int BONUS_TIME = 2;
    /** 抓星星（星之力加成）成功率倍率：rate * 1.05，上限 1000。 */
    public static final double ADD_SUCCESS_MULTIPLIER = 1.05;

    /** 普通装备每档 reqLevel 上限（<95/95/108/118/128/138+）。 */
    private static final int[] NORMAL_LEVEL_GATES = {95, 108, 118, 128, 138};
    private static final int[] NORMAL_MAX_STARS = {5, 8, 10, 15, 20, 25};
    private static final int[] SUPERIOR_MAX_STARS = {3, 5, 8, 10, 12, 15};

    /** 普通装 0→1 .. 14→15 基础成功率（千分比）。 */
    private static final int[] NORMAL_SUCCESS_LOW = {
            950, 900, 850, 800, 750, 700, 650, 600, 550, 500, 450, 400, 350, 300, 300
    };

    /** 普通装 15→16 .. 24→25 破坏率（千分比）；15 星以下为 0。 */
    private static final int[] NORMAL_DESTROY = {
            0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0,
            21, 21, 21, 28, 28, 70, 70, 194, 294, 396
    };

    /** 普通装 10→11 .. 14→15 官方分母（对应 exp=2.7 的近似阶梯）。 */
    private static final double[] LOW_MID_DIVISOR = {40000, 22000, 15000, 11000, 7500};

    /**
     * 按装备需求等级与极真标记取星之力上限。
     * 普通：<95→5, <108→8, <118→10, <128→15, <138→20, >=138→25；
     * 极真：<95→3, <108→5, <118→8, <128→10, <138→12, >=138→15。
     */
    public static int maxStar(int reqLevel, boolean superior) {
        int tier = 0;
        while (tier < NORMAL_LEVEL_GATES.length && reqLevel >= NORMAL_LEVEL_GATES[tier]) {
            tier++;
        }
        return superior ? SUPERIOR_MAX_STARS[tier] : NORMAL_MAX_STARS[tier];
    }

    /** 按当前星数取基础成功率（千分比），极真装与普通装同表。 */
    public static int successRatePerMil(int star, boolean superior) {
        if (star < 0) {
            return NORMAL_SUCCESS_LOW[0];
        }
        if (star <= 14) {
            return NORMAL_SUCCESS_LOW[star];
        }
        if (star <= 21) {
            return 300;
        }
        if (star == 22) {
            return 30;
        }
        if (star == 23) {
            return 20;
        }
        if (star == 24) {
            return 10;
        }
        return 0;
    }

    /** 抓星星加成后的最终成功率（千分比）：Math.min(1000, round(rate * 1.05))。 */
    public static int boostedSuccessRatePerMil(int star, boolean superior, boolean addSuccess) {
        int rate = successRatePerMil(star, superior);
        return addSuccess ? Math.min(RATE_SCALE, (int) Math.round(rate * ADD_SUCCESS_MULTIPLIER)) : rate;
    }

    /**
     * 破坏率（千分比）：普通装 15 星以下为 0，12~16 星勾选防爆时为 0；极真装无防爆豁免。
     * 15→16=21, 16→17=21, 17→18=21, 18→19=28, 19→20=28,
     * 20→21=70, 21→22=70, 22→23=194, 23→24=294, 24→25=396。
     */
    public static int destroyRatePerMil(int star, boolean superior, boolean safeguard) {
        if (star < 0 || star >= NORMAL_DESTROY.length) {
            return 0;
        }
        if (!superior && safeguard && star >= 12 && star <= 16) {
            return 0;
        }
        return NORMAL_DESTROY[star];
    }

    /** 是否允许勾选防爆：仅普通装 12~16 星。 */
    public static boolean canSafeguard(int star, boolean superior) {
        return !superior && star >= 12 && star <= 16;
    }

    /** 失败是否掉星：普通装 star > 10 且 15/20 安全线不掉星；极真装按 15/20 安全线。 */
    public static boolean isDropOnFail(int star, boolean superior) {
        if (star <= 10 || star == 15 || star == 20) {
            return false;
        }
        return superior ? star < maxStar(138, true) : star < MAX_STAR;
    }

    /**
     * 官方金币阶梯公式：
     * 100 * round((1000 + reqLevel^3 * (star+1)^exp / div) / 100.0)
     * 0~9 星 exp=1, div=2500；10~14 星 exp=2.7, div=40000/22000/15000/11000/7500；
     * 15~24 星 exp=2.7, div=20000；勾选防爆时费用 ×2。
     */
    public static long mesoCost(int reqLevel, int star, boolean superior, boolean safeguard) {
        if (star < 0 || star >= MAX_STAR) {
            return 0L;
        }
        double exp;
        double div;
        if (star <= 9) {
            exp = 1.0;
            div = 2500.0;
        } else if (star <= 14) {
            exp = 2.7;
            div = LOW_MID_DIVISOR[star - 10];
        } else {
            exp = 2.7;
            div = 20000.0;
        }
        double raw = 1000.0 + Math.pow(Math.max(0, reqLevel), 3) * Math.pow(star + 1, exp) / div;
        long cost = (long) (100.0 * Math.round(raw / 100.0));
        if (safeguard) {
            cost *= 2L;
        }
        return cost;
    }
}
