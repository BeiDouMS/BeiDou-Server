package org.gms.combat.element;

import org.gms.server.life.ElementalEffectiveness;

import java.util.function.Function;

/**
 * 元素属性伤害纯函数结算器（无 DB/Spring 依赖，可直接单元测试）。
 *
 * <p>核心规则（开发详细文档 §1.2）：
 * <ul>
 *   <li>技能原生元素 {@code skillElem != NEUTRAL}：主伤害保留 skillElem，绝不被左轮覆盖；</li>
 *   <li>{@code skillElem == NEUTRAL}：主伤害继承左轮 activeElem（或圣骑士 WK_CHARGE 充能元素）；</li>
 *   <li>独立追伤段仅在 enabled && secondaryLineEnabled && activeElem != NEUTRAL && baseMainDmg > 0 时结算；</li>
 *   <li>同源共鸣：skillElem != NEUTRAL 且 skillElem == activeElem 时追伤 ×(1 + sameOriginBonus)；</li>
 *   <li>免疫：penRate >= breakImmunePen 或 canBreakImmune 时降级为 breakImmuneMult(0.25) + TAG_BREAK，否则 1 点 + TAG_IMMUNE。</li>
 * </ul>
 */
public final class ElementalDamageResolver {

    private ElementalDamageResolver() {
    }

    /** 无怪物/无克制信息时的空结果（主伤害保持原样、无追伤）。 */
    public static final ElementalDamageResult NO_BONUS = ElementalDamageResult.builder()
            .mainElemCode((byte) 0)
            .activeElemCode((byte) 0)
            .mainTag(ElementalDamageResult.TAG_NORMAL)
            .bonusTag(ElementalDamageResult.TAG_NORMAL)
            .mainMult(1.0)
            .bonusDamage(0L)
            .isSameOrigin(false)
            .build();

    /**
     * 计算属性克制/抗性/破免倍率及标签。
     *
     * @param elem            攻击者元素编码 0..6
     * @param effectiveness   怪物对该元素的有效性（null 视为 NORMAL）
     * @param penRate         属性穿透率（0.0..1.0）
     * @param canBreakImmune  是否具备破免能力（6 件及以上共鸣）
     * @param weakBonus       克制倍率加成（0.0..0.35）
     * @param cfg             热配置
     * @return 长度为 2 的数组：[倍率, 标签]
     */
    public static double[] calcElemMultiplier(ElementCode elem,
                                              ElementalEffectiveness effectiveness,
                                              double penRate,
                                              boolean canBreakImmune,
                                              double weakBonus,
                                              ElementalConfig cfg) {
        ElementalConfig c = cfg == null ? ElementalConfig.defaults() : cfg;
        if (elem == null || elem == ElementCode.NEUTRAL || effectiveness == null) {
            return new double[]{1.0, ElementalDamageResult.TAG_NORMAL};
        }
        return switch (effectiveness) {
            case WEAK -> new double[]{
                    Math.min(ElementalConfig.WEAK_MULT_CAP, c.getWeakBaseMult() + Math.max(0.0, weakBonus)),
                    ElementalDamageResult.TAG_WEAK
            };
            case NORMAL, NEUTRAL -> new double[]{1.0, ElementalDamageResult.TAG_NORMAL};
            case STRONG -> new double[]{
                    Math.min(1.0, c.getResistBaseMult() + Math.max(0.0, penRate)),
                    ElementalDamageResult.TAG_RESIST
            };
            case IMMUNE -> {
                if (penRate >= c.getBreakImmunePen() || canBreakImmune) {
                    yield new double[]{c.getBreakImmuneMult(), ElementalDamageResult.TAG_BREAK};
                }
                yield new double[]{0.0, ElementalDamageResult.TAG_IMMUNE};
            }
        };
    }

    /** 属强递减收益倍率：M_power = 1 + effectivePower / (powerDivisor + powerDiminish * effectivePower)。 */
    public static double powerMultiplier(int effectivePower, ElementalConfig cfg) {
        ElementalConfig c = cfg == null ? ElementalConfig.defaults() : cfg;
        double power = Math.max(0.0, effectivePower);
        double denom = c.getPowerDivisor() + c.getPowerDiminish() * power;
        if (denom <= 0.0) {
            return 1.0;
        }
        return 1.0 + power / denom;
    }

    /**
     * 结算一次攻击的主伤害元素倍率与独立元素追伤段。
     *
     * @param snap           角色元素快照（null 视为 EMPTY）
     * @param skillElem      技能原生元素编码（Neutral 时继承左轮/WK_CHARGE）
     * @param wkChargeElem   圣骑士 WK_CHARGE 充能元素（无充能时传 NEUTRAL）
     * @param baseMainDmg    主伤害基准值（追伤段计算基数，应取主伤害结算前的值）
     * @param effectiveness  按元素编码查询怪物克制关系的函数
     * @param cfg            热配置（null 时取默认值）
     */
    public static ElementalDamageResult resolve(ElementalSnapshot snap,
                                                ElementCode skillElem,
                                                ElementCode wkChargeElem,
                                                long baseMainDmg,
                                                Function<ElementCode, ElementalEffectiveness> effectiveness,
                                                ElementalConfig cfg) {
        ElementalConfig c = cfg == null ? ElementalConfig.defaults() : cfg;
        ElementalSnapshot s = snap == null ? ElementalSnapshot.EMPTY : snap;
        Function<ElementCode, ElementalEffectiveness> eff = effectiveness == null
                ? e -> ElementalEffectiveness.NORMAL : effectiveness;

        ElementCode nativeSkill = skillElem == null ? ElementCode.NEUTRAL : skillElem;
        ElementCode active = ElementCode.fromCode(s.getActiveElem());
        ElementCode charge = wkChargeElem == null ? ElementCode.NEUTRAL : wkChargeElem;

        // 主伤害元素判定：技能原生元素绝不污染；无属性技能继承 WK_CHARGE 或左轮激活元素
        ElementCode mainElem = nativeSkill != ElementCode.NEUTRAL
                ? nativeSkill
                : (charge != ElementCode.NEUTRAL ? charge : active);

        double penRate = Math.min(1.0, Math.max(0.0, s.getEffectivePenBp() / 10000.0));
        double weakBonus = Math.min(0.35, Math.max(0.0, s.getEffectiveWeakBonusBp() / 10000.0));
        boolean canBreak = s.canBreakImmune();

        if (!c.isEnabled()) {
            return ElementalDamageResult.builder()
                    .mainElemCode(mainElem.getCode())
                    .activeElemCode(active.getCode())
                    .mainTag(ElementalDamageResult.TAG_NORMAL)
                    .bonusTag(ElementalDamageResult.TAG_NORMAL)
                    .mainMult(1.0)
                    .bonusDamage(0L)
                    .isSameOrigin(false)
                    .build();
        }

        double[] mainCalc = calcElemMultiplier(mainElem, eff.apply(mainElem), penRate, canBreak, weakBonus, c);
        boolean sameOrigin = nativeSkill != ElementCode.NEUTRAL && nativeSkill == active;
        long bonusDamage = 0L;
        byte bonusTag = ElementalDamageResult.TAG_NORMAL;

        if (c.isSecondaryLineEnabled() && active != ElementCode.NEUTRAL && baseMainDmg > 0) {
            double[] bonusCalc = calcElemMultiplier(active, eff.apply(active), penRate, canBreak, weakBonus, c);
            double bonusRatio = Math.min(1.20, Math.max(0.0,
                    c.getBaseBonusRatio() + s.getEffectiveBonusRatioBp() / 10000.0));
            double mPower = powerMultiplier(s.getEffectivePower(), c);
            double sameOriginMult = sameOrigin ? (1.0 + c.getSameOriginBonus()) : 1.0;
            double val = baseMainDmg * bonusRatio * mPower * sameOriginMult * bonusCalc[0];
            // 免疫且未破免：追伤段保底 1 点（飘 IMMUNE）；其它情况四舍五入，至少 1 点
            bonusDamage = bonusCalc[0] == 0.0 ? 1L : Math.max(1L, Math.round(val));
            bonusTag = (byte) bonusCalc[1];
        }

        return ElementalDamageResult.builder()
                .mainElemCode(mainElem.getCode())
                .activeElemCode(active.getCode())
                .mainTag((byte) mainCalc[1])
                .bonusTag(bonusTag)
                .mainMult(mainCalc[0])
                .bonusDamage(bonusDamage)
                .isSameOrigin(sameOrigin)
                .build();
    }

    /**
     * 便捷重载：无 WK_CHARGE 充能元素。
     */
    public static ElementalDamageResult resolve(ElementalSnapshot snap,
                                                ElementCode skillElem,
                                                long baseMainDmg,
                                                Function<ElementCode, ElementalEffectiveness> effectiveness,
                                                ElementalConfig cfg) {
        return resolve(snap, skillElem, ElementCode.NEUTRAL, baseMainDmg, effectiveness, cfg);
    }
}
