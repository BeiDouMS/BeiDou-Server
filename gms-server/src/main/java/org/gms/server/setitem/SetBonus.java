package org.gms.server.setitem;

import java.util.HashMap;
import java.util.Map;

/**
 * 套装单档位/汇总加成数据 — s9 轻量版（2026-11-18）。
 *
 * <p>与 xy 分支同名类的差异：s9 无 combat.stat.CombatStatProfile/CombatStatType 框架，
 * 故战斗百分比一律用字符串 key 存在 {@link #combatStats}，不依赖枚举类。
 * 固定数值字段与 tiers_json 的 stats/statsPercent 一一对应。
 */
public class SetBonus {
    public int requiredCount;
    /** 档位是否启用；false 不参与累加与 tooltip */
    public boolean tierEnabled = true;

    // --- 固定数值（tiers_json stats.*）---
    public int str, dex, int_, luk;
    public int pad, mad, pdd, mdd;
    public int acc, eva, mhp, mmp, speed, jump;

    // --- 基础百分比（tiers_json statsPercent.*，按裸属性）---
    public int strR, dexR, intR, lukR, mhpR, mmpR;

    // --- 战斗属性百分比（combatStats.* + finalDamage），字符串 key ---
    public final Map<String, Integer> combatStats = new HashMap<>();

    /** 技能展示加成（0x17A），不写基础等级 */
    public final Map<Integer, Integer> skillLevels = new HashMap<>();
    /** 技能段数等扩展 */
    public final java.util.List<SetSkillMod> skillMods = new java.util.ArrayList<>();

    public SetBonus() { }
    public SetBonus(int requiredCount) { this.requiredCount = requiredCount; }

    /** 各档百分比先累加，再按裸属性向零取整。 */
    public static int percent(int base, int rate) {
        return (int) ((long) base * rate / 100);
    }

    public void putCombatStat(String key, int value) {
        if (key == null || value == 0) return;
        combatStats.merge(key, value, Integer::sum);
    }

    public int getCombatStat(String key) {
        return combatStats.getOrDefault(key, 0);
    }

    /** 低档累加：另一档位并入本对象（固定数值/百分比相加，战斗属性按 key 累加）。 */
    public void merge(SetBonus other) {
        if (other == null) return;
        str += other.str; dex += other.dex; int_ += other.int_; luk += other.luk;
        pad += other.pad; mad += other.mad; pdd += other.pdd; mdd += other.mdd;
        acc += other.acc; eva += other.eva; mhp += other.mhp; mmp += other.mmp;
        speed += other.speed; jump += other.jump;
        strR += other.strR; dexR += other.dexR; intR += other.intR; lukR += other.lukR;
        mhpR += other.mhpR; mmpR += other.mmpR;
        for (Map.Entry<String, Integer> e : other.combatStats.entrySet())
            combatStats.merge(e.getKey(), e.getValue(), Integer::sum);
        for (Map.Entry<Integer, Integer> e : other.skillLevels.entrySet())
            skillLevels.merge(e.getKey(), e.getValue(), Integer::sum);
        skillMods.addAll(other.skillMods);
    }

    public boolean isEmpty() {
        return str == 0 && dex == 0 && int_ == 0 && luk == 0 && pad == 0 && mad == 0
                && pdd == 0 && mdd == 0 && acc == 0 && eva == 0 && mhp == 0 && mmp == 0
                && speed == 0 && jump == 0 && strR == 0 && dexR == 0 && intR == 0 && lukR == 0
                && mhpR == 0 && mmpR == 0 && combatStats.isEmpty() && skillLevels.isEmpty()
                && skillMods.isEmpty();
    }
}
