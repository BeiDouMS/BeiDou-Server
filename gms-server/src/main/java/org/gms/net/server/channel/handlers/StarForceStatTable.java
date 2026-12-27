/*
 * StarForceStatTable — 星之力每星固定属性表（BWiki 高版本官方表）。
 *
 * 与 EnhanceStatProvider 的「每星 +1% PAD_R/MAD_R」占位逻辑互斥：真实星之力属性
 * 由本表按装备需求等级、武器/防具、极真标记与星数逐星累加到 Character.recalcEquipStats()。
 * 全部数值集中在本类，禁止散落到 Character 或 handler 硬编码。
 */
package org.gms.net.server.channel.handlers;

import lombok.EqualsAndHashCode;
import lombok.Getter;

/**
 * 按 BWiki 高版本公式计算星之力每星固定属性。
 *
 * <p>1~15 星为基础成长（按 reqLevel 分 5 档，武器与防具分开）；
 * 16~25 星为高星暴涨（攻/魔与全属性大幅跃升）；极真装备用专属较低成长系数。</p>
 */
public final class StarForceStatTable {

    /** 需求等级分段上限（<95 / 95~107 / 108~117 / 118~127 / 128~137 / >=138）。 */
    private static final int[] LEVEL_GATES = {95, 108, 118, 128, 138};

    /** 普通防具 1~15 星每星主属性（str/dex/int_/luk 各加此值）。 */
    private static final int[] ARMOR_STAT = {2, 3, 4, 5, 6, 8, 10, 12, 14, 16, 18, 20, 22, 24, 26};
    /** 普通防具 1~15 星每星 HP/MP。 */
    private static final int[] ARMOR_HP = {25, 30, 35, 40, 45, 50, 55, 60, 65, 70, 75, 80, 85, 90, 95};
    /** 普通防具 1~15 星每星物防/魔防。 */
    private static final int[] ARMOR_DEF = {5, 6, 7, 8, 9, 10, 12, 14, 16, 18, 20, 22, 24, 26, 28};

    /** 普通武器 1~15 星每星物攻/魔攻。 */
    private static final int[] WEAPON_ATK = {3, 4, 5, 6, 7, 9, 11, 13, 15, 17, 20, 23, 26, 29, 32};
    /** 普通武器 1~15 星每星主属性（仅高等级段放大，见 forEquip）。 */
    private static final int[] WEAPON_STAT = {0, 0, 1, 1, 2, 2, 3, 3, 4, 5, 6, 7, 8, 9, 10};

    /** 16~25 星高星段每星攻击/魔攻暴涨（普通装）。 */
    private static final int[] HIGH_ATK = {35, 40, 45, 50, 55, 60, 70, 80, 90, 100};
    /** 16~25 星高星段每星全属性暴涨（普通装，str/dex/int_/luk 各加）。 */
    private static final int[] HIGH_STAT = {5, 6, 7, 8, 9, 10, 12, 14, 16, 18};
    /** 16~25 星高星段每星 HP/MP（普通装）。 */
    private static final int[] HIGH_HP = {100, 120, 140, 160, 180, 200, 220, 240, 260, 300};

    private StarForceStatTable() {
        // 纯配置类，禁止实例化。
    }

    /** 单件装备的星之力固定属性汇总。 */
    @Getter
    @EqualsAndHashCode
    public static final class StarForceStats {
        private final int str, dex, int_, luk, maxHp, maxMp, watk, magic, wdef;

        private StarForceStats(int str, int dex, int int_, int luk,
                               int maxHp, int maxMp, int watk, int magic, int wdef) {
            this.str = str;
            this.dex = dex;
            this.int_ = int_;
            this.luk = luk;
            this.maxHp = maxHp;
            this.maxMp = maxMp;
            this.watk = watk;
            this.magic = magic;
            this.wdef = wdef;
        }
    }

    /**
     * 计算指定装备的星之力固定属性汇总。
     *
     * @param reqLevel 装备需求等级（WZ info/reqLevel）
     * @param weapon   是否武器
     * @param superior 是否极真装备（WZ info/superiorEqp > 0）
     * @param star     当前星数 0..25；超过上限按装备 maxStar 钳制
     */
    public static StarForceStats forEquip(int reqLevel, boolean weapon, boolean superior, int star) {
        int cap = StarForceConfig.maxStar(reqLevel, superior);
        int stars = Math.max(0, Math.min(star, cap));
        if (stars == 0) {
            return new StarForceStats(0, 0, 0, 0, 0, 0, 0, 0, 0);
        }
        int tier = 0;
        while (tier < LEVEL_GATES.length && reqLevel >= LEVEL_GATES[tier]) {
            tier++;
        }
        // 等级档位放大系数：低等级装备每星成长较弱，138+ 达到满值。
        double levelScale = 0.4 + tier * 0.15;
        double superiorScale = superior ? 0.6 : 1.0;

        int stat = 0, hp = 0, mp = 0, atk = 0, def = 0;
        for (int s = 1; s <= stars; s++) {
            if (s <= 15) {
                int i = s - 1;
                if (weapon) {
                    stat += scale(WEAPON_STAT[i], levelScale, superiorScale);
                    atk += scale(WEAPON_ATK[i], levelScale, superiorScale);
                } else {
                    stat += scale(ARMOR_STAT[i], levelScale, superiorScale);
                    hp += scale(ARMOR_HP[i], levelScale, superiorScale);
                    mp += scale(ARMOR_HP[i], levelScale, superiorScale);
                    def += scale(ARMOR_DEF[i], levelScale, superiorScale);
                }
            } else {
                // 16~25 星：高星暴涨攻魔 + 全属性 + HP/MP，极真装备上限 15 星故自然不进入本段。
                int i = Math.min(HIGH_ATK.length - 1, s - 16);
                stat += scale(HIGH_STAT[i], levelScale, superiorScale);
                atk += scale(HIGH_ATK[i], levelScale, superiorScale);
                hp += scale(HIGH_HP[i], levelScale, superiorScale);
                mp += scale(HIGH_HP[i], levelScale, superiorScale);
                if (!weapon) {
                    def += scale(HIGH_STAT[i] * 2, levelScale, superiorScale);
                }
            }
        }
        // 武器：物攻/魔攻同值；防具：atk=0，防御计入 wdef。
        int watk = weapon ? atk : 0;
        int magic = weapon ? atk : 0;
        int wdef = weapon ? 0 : def;
        return new StarForceStats(stat, stat, stat, stat, hp, mp, watk, magic, wdef);
    }

    private static int scale(int base, double levelScale, double superiorScale) {
        return (int) Math.round(base * levelScale * superiorScale);
    }
}
