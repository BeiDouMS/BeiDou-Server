package org.gms.combat.element;

import lombok.Builder;
import lombok.Value;

/**
 * 单次攻击的独立元素追伤段结算结果（主伤害元素判定与追伤段分离）。
 * 标签与 0x374F 协议一致：0=NORMAL, 1=WEAK, 2=RESIST, 3=BREAK, 4=IMMUNE。
 */
@Value
@Builder
public class ElementalDamageResult {

    public static final byte TAG_NORMAL = 0;
    public static final byte TAG_WEAK = 1;
    public static final byte TAG_RESIST = 2;
    public static final byte TAG_BREAK = 3;
    public static final byte TAG_IMMUNE = 4;

    /** 主伤害采用的元素编码（技能原生元素优先，NEUTRAL 时继承左轮激活元素）。 */
    byte mainElemCode;

    /** 左轮激活元素编码（0..6）。 */
    byte activeElemCode;

    /** 主伤害元素克制标签（0..4），0x374F 只下发追伤段标签。 */
    byte mainTag;

    /** 追伤段元素克制标签（0..4）。 */
    byte bonusTag;

    /** 主伤害元素克制/抗性/破免倍率（未启用元素系统时为 1.0）。 */
    double mainMult;

    /** 独立属性追伤段伤害值（免疫未破免时为 1）。 */
    long bonusDamage;

    /** 是否触发同源共鸣（技能原生元素 != 0 且 == 左轮激活元素）。 */
    boolean isSameOrigin;
}
