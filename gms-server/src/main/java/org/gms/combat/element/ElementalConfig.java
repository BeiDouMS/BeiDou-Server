package org.gms.combat.element;

import lombok.Builder;
import lombok.Value;
import org.gms.config.GameConfig;

/**
 * 元素属性伤害系统热配置快照，读取 GameConfig 中 type='elemental'、subType='system' 的参数。
 * 纯配置值对象：无 Spring 上下文（如单元测试）时全部回退到与 Flyway V1.11.86 一致的默认值。
 */
@Value
@Builder(toBuilder = true)
public class ElementalConfig {

    public static final String TYPE = "elemental";
    public static final String SUB_TYPE = "system";

    boolean enabled;
    int switchCooldownMs;
    double powerDivisor;
    double powerDiminish;
    double offElementRatio;
    double baseBonusRatio;
    double sameOriginBonus;
    double weakBaseMult;
    double resistBaseMult;
    double breakImmunePen;
    double breakImmuneMult;
    boolean secondaryLineEnabled;

    /** 克制倍率上限（1.50 + weakBonus，封顶 1.85）。 */
    public static final double WEAK_MULT_CAP = 1.85;

    public static ElementalConfig defaults() {
        return ElementalConfig.builder()
                .enabled(true)
                .switchCooldownMs(1000)
                .powerDivisor(220.0)
                .powerDiminish(0.3)
                .offElementRatio(0.25)
                .baseBonusRatio(0.15)
                .sameOriginBonus(0.15)
                .weakBaseMult(1.5)
                .resistBaseMult(0.5)
                .breakImmunePen(0.30)
                .breakImmuneMult(0.25)
                .secondaryLineEnabled(true)
                .build();
    }

    /** 从 GameConfig 实时读取；任一参数缺失或类型非法时回退默认值。 */
    public static ElementalConfig load() {
        ElementalConfig d = defaults();
        return d.toBuilder()
                .enabled(bool("enabled", d.isEnabled()))
                .switchCooldownMs(intVal("switch_cooldown_ms", d.getSwitchCooldownMs()))
                .powerDivisor(doubleVal("power_divisor", d.getPowerDivisor()))
                .powerDiminish(doubleVal("power_diminish", d.getPowerDiminish()))
                .offElementRatio(doubleVal("off_element_ratio", d.getOffElementRatio()))
                .baseBonusRatio(doubleVal("base_bonus_ratio", d.getBaseBonusRatio()))
                .sameOriginBonus(doubleVal("same_origin_bonus", d.getSameOriginBonus()))
                .weakBaseMult(doubleVal("weak_base_mult", d.getWeakBaseMult()))
                .resistBaseMult(doubleVal("resist_base_mult", d.getResistBaseMult()))
                .breakImmunePen(doubleVal("break_immune_pen", d.getBreakImmunePen()))
                .breakImmuneMult(doubleVal("break_immune_mult", d.getBreakImmuneMult()))
                .secondaryLineEnabled(bool("secondary_line_enabled", d.isSecondaryLineEnabled()))
                .build();
    }

    private static boolean bool(String key, boolean fallback) {
        Boolean v = GameConfig.get(TYPE, SUB_TYPE, key, (Boolean) null);
        return v == null ? fallback : v;
    }

    private static int intVal(String key, int fallback) {
        Integer v = GameConfig.get(TYPE, SUB_TYPE, key, (Integer) null);
        return v == null ? fallback : v;
    }

    private static double doubleVal(String key, double fallback) {
        Double v = GameConfig.get(TYPE, SUB_TYPE, key, (Double) null);
        if (v == null) {
            Integer i = GameConfig.get(TYPE, SUB_TYPE, key, (Integer) null);
            return i == null ? fallback : i.doubleValue();
        }
        return v;
    }
}
