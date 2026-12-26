package org.gms.combat.element;

import org.gms.server.life.ElementalEffectiveness;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 元素属性伤害核心公式单元测试（纯 JUnit 5，无 MySQL/Spring 依赖）。
 */
class ElementalDamageResolverTest {

    private static final ElementalConfig CFG = ElementalConfig.defaults();

    /** 暗/不死怪（H3 D1）：弱圣、免疫暗。 */
    private static final Map<ElementCode, ElementalEffectiveness> UNDEAD_DARK =
            Map.of(ElementCode.HOLY, ElementalEffectiveness.WEAK,
                    ElementCode.DARKNESS, ElementalEffectiveness.IMMUNE);

    private static ElementalSnapshot snap(byte active, int power, int penBp, int bonusBp, int weakBp,
                                          int resonanceCount, int[] powerByElem, int[] countByElem) {
        return ElementalSnapshot.builder()
                .activeElem(active)
                .unlockedMask((byte) 0x3F)
                .equippedMask((byte) 0x3F)
                .effectiveUnlockedMask((byte) 0x3F)
                .resonanceCount(resonanceCount)
                .resonanceTier((byte) (resonanceCount >= 9 ? 3 : resonanceCount >= 6 ? 2 : resonanceCount >= 3 ? 1 : 0))
                .effectivePower(power)
                .effectivePenBp(penBp)
                .effectiveBonusRatioBp(bonusBp)
                .effectiveWeakBonusBp(weakBp)
                .powerByElem(powerByElem)
                .countByElem(countByElem)
                .build();
    }

    private static ElementalSnapshot simpleSnap(byte active, int power, int penBp, int bonusBp, int weakBp) {
        int[] powers = new int[7];
        int[] counts = new int[7];
        if (active > 0) {
            powers[active] = power;
            counts[active] = 3;
        }
        return snap(active, power, penBp, bonusBp, weakBp, active > 0 ? 3 : 0, powers, counts);
    }

    /** 1. 属强递减公式：50 / 150 / 300。 */
    @Test
    void powerDiminishingReturns() {
        assertEquals(1.0 + 50.0 / (220.0 + 0.3 * 50), ElementalDamageResolver.powerMultiplier(50, CFG), 1e-9);
        assertEquals(1.0 + 150.0 / (220.0 + 0.3 * 150), ElementalDamageResolver.powerMultiplier(150, CFG), 1e-9);
        assertEquals(1.0 + 300.0 / (220.0 + 0.3 * 300), ElementalDamageResolver.powerMultiplier(300, CFG), 1e-9);
        // 单调递增但收益递减
        double m50 = ElementalDamageResolver.powerMultiplier(50, CFG) - 1;
        double m150 = ElementalDamageResolver.powerMultiplier(150, CFG) - 1;
        double m300 = ElementalDamageResolver.powerMultiplier(300, CFG) - 1;
        assertTrue(m50 / 50 > m150 / 150);
        assertTrue(m150 / 150 > m300 / 300);
    }

    /** 2. 克制 / 普通 / 抗性 / 穿透 mitigation。 */
    @Test
    void weaknessNormalResistancePenetration() {
        double[] weak = ElementalDamageResolver.calcElemMultiplier(
                ElementCode.HOLY, ElementalEffectiveness.WEAK, 0.0, false, 0.05, CFG);
        assertEquals(1.55, weak[0], 1e-9);
        assertEquals(ElementalDamageResult.TAG_WEAK, (int) weak[1]);

        double[] normal = ElementalDamageResolver.calcElemMultiplier(
                ElementCode.FIRE, ElementalEffectiveness.NORMAL, 0.2, false, 0.0, CFG);
        assertEquals(1.0, normal[0], 1e-9);
        assertEquals(ElementalDamageResult.TAG_NORMAL, (int) normal[1]);

        double[] resist = ElementalDamageResolver.calcElemMultiplier(
                ElementCode.FIRE, ElementalEffectiveness.STRONG, 0.15, false, 0.0, CFG);
        assertEquals(0.65, resist[0], 1e-9);
        assertEquals(ElementalDamageResult.TAG_RESIST, (int) resist[1]);

        double[] resistCapped = ElementalDamageResolver.calcElemMultiplier(
                ElementCode.FIRE, ElementalEffectiveness.STRONG, 0.8, false, 0.0, CFG);
        assertEquals(1.0, resistCapped[0], 1e-9);
    }

    /** 3. 免疫钳制(1) vs 破免（pen>=30% 或 6 件共鸣 -> 0.25x + TAG_BREAK）。 */
    @Test
    void immuneClampAndBreakImmune() {
        double[] immune = ElementalDamageResolver.calcElemMultiplier(
                ElementCode.DARKNESS, ElementalEffectiveness.IMMUNE, 0.29, false, 0.0, CFG);
        assertEquals(0.0, immune[0], 1e-9);
        assertEquals(ElementalDamageResult.TAG_IMMUNE, (int) immune[1]);

        double[] breakByPen = ElementalDamageResolver.calcElemMultiplier(
                ElementCode.DARKNESS, ElementalEffectiveness.IMMUNE, 0.30, false, 0.0, CFG);
        assertEquals(0.25, breakByPen[0], 1e-9);
        assertEquals(ElementalDamageResult.TAG_BREAK, (int) breakByPen[1]);

        double[] breakByResonance = ElementalDamageResolver.calcElemMultiplier(
                ElementCode.DARKNESS, ElementalEffectiveness.IMMUNE, 0.0, true, 0.0, CFG);
        assertEquals(0.25, breakByResonance[0], 1e-9);
        assertEquals(ElementalDamageResult.TAG_BREAK, (int) breakByResonance[1]);

        ElementalSnapshot s = simpleSnap(ElementCode.DARKNESS.getCode(), 100, 0, 0, 0);
        ElementalDamageResult res = ElementalDamageResolver.resolve(s, ElementCode.NEUTRAL,
                1000, e -> UNDEAD_DARK.getOrDefault(e, ElementalEffectiveness.NORMAL), CFG);
        assertEquals(1L, res.getBonusDamage());
        assertEquals(ElementalDamageResult.TAG_IMMUNE, res.getBonusTag());
    }

    /** 4. 牧师治愈术（2301002, HOLY）vs 暗/不死怪：主伤害绝不被左轮污染。 */
    @Test
    void priestHealVsUndeadDark() {
        int[] powers = new int[7];
        int[] counts = new int[7];
        powers[ElementCode.HOLY.getCode()] = 300;
        counts[ElementCode.HOLY.getCode()] = 3;
        powers[ElementCode.DARKNESS.getCode()] = 300;
        counts[ElementCode.DARKNESS.getCode()] = 3;

        // 左轮切圣 H：主伤害 H 弱圣 1.5x；追伤同源 +15% × H 弱点 1.5x
        ElementalSnapshot holySnap = snap(ElementCode.HOLY.getCode(), 300, 0, 0, 0, 3, powers, counts);
        ElementalDamageResult holy = ElementalDamageResolver.resolve(holySnap, ElementCode.HOLY,
                1000, e -> UNDEAD_DARK.getOrDefault(e, ElementalEffectiveness.NORMAL), CFG);
        assertEquals(ElementCode.HOLY.getCode(), holy.getMainElemCode());
        assertEquals(1.5, holy.getMainMult(), 1e-9);
        assertEquals(ElementalDamageResult.TAG_WEAK, holy.getMainTag());
        assertTrue(holy.isSameOrigin());
        double mPower = ElementalDamageResolver.powerMultiplier(300, CFG);
        assertEquals(Math.round(1000 * 0.15 * mPower * 1.15 * 1.5), holy.getBonusDamage());
        assertEquals(ElementalDamageResult.TAG_WEAK, holy.getBonusTag());

        // 左轮切暗 D：主伤害仍为 H 弱圣 1.5x（完全不受损）；追伤按 D 免疫 1 点
        ElementalSnapshot darkSnap = snap(ElementCode.DARKNESS.getCode(), 300, 0, 0, 0, 3, powers, counts);
        ElementalDamageResult dark = ElementalDamageResolver.resolve(darkSnap, ElementCode.HOLY,
                1000, e -> UNDEAD_DARK.getOrDefault(e, ElementalEffectiveness.NORMAL), CFG);
        assertEquals(ElementCode.HOLY.getCode(), dark.getMainElemCode());
        assertEquals(1.5, dark.getMainMult(), 1e-9);
        assertFalse(dark.isSameOrigin());
        assertEquals(1L, dark.getBonusDamage());
        assertEquals(ElementalDamageResult.TAG_IMMUNE, dark.getBonusTag());

        // 破免后暗追伤段按 0.25x
        ElementalSnapshot darkBreak = darkSnap.toBuilder().effectivePenBp(3000).build();
        ElementalDamageResult broken = ElementalDamageResolver.resolve(darkBreak, ElementCode.HOLY,
                1000, e -> UNDEAD_DARK.getOrDefault(e, ElementalEffectiveness.NORMAL), CFG);
        assertEquals(Math.round(1000 * 0.15 * mPower * 0.25), broken.getBonusDamage());
        assertEquals(ElementalDamageResult.TAG_BREAK, broken.getBonusTag());
    }

    /** 5. 普攻 / 物理技能（skillElem = NEUTRAL）继承左轮激活元素与 WK_CHARGE。 */
    @Test
    void neutralSkillInheritsActiveElement() {
        ElementalSnapshot fireSnap = simpleSnap(ElementCode.FIRE.getCode(), 100, 0, 0, 0);
        ElementalDamageResult res = ElementalDamageResolver.resolve(fireSnap, ElementCode.NEUTRAL,
                1000, e -> ElementCode.FIRE.equals(e)
                        ? ElementalEffectiveness.WEAK : ElementalEffectiveness.NORMAL, CFG);
        assertEquals(ElementCode.FIRE.getCode(), res.getMainElemCode());
        assertEquals(1.5, res.getMainMult(), 1e-9);
        assertFalse(res.isSameOrigin());

        // 圣骑士 WK_CHARGE 优先于左轮提供主伤害元素
        ElementalDamageResult charged = ElementalDamageResolver.resolve(fireSnap, ElementCode.NEUTRAL,
                ElementCode.HOLY, 1000,
                e -> ElementCode.HOLY.equals(e) ? ElementalEffectiveness.WEAK : ElementalEffectiveness.NORMAL, CFG);
        assertEquals(ElementCode.HOLY.getCode(), charged.getMainElemCode());
        assertEquals(1.5, charged.getMainMult(), 1e-9);
    }

    /** 6. 副属性 25% 折算与 3/6/9 共鸣档位加成。 */
    @Test
    void offElementConversionAndResonanceTiers() {
        int[] powers = new int[7];
        int[] counts = new int[7];
        powers[1] = 100;  // 主元素 100
        powers[2] = 200;  // 副元素 200 → 折算 50
        powers[3] = 100;  // 副元素 100 → 折算 25
        counts[1] = 9;
        counts[2] = 3;
        counts[3] = 3;

        ElementalSnapshot s3 = snap((byte) 1, 175, 0, 1000, 0, 3, powers, counts);
        ElementalDamageResult r3 = ElementalDamageResolver.resolve(s3, ElementCode.NEUTRAL,
                1000, e -> ElementalEffectiveness.NORMAL, CFG);
        assertEquals(Math.round(1000 * (0.15 + 0.10) * ElementalDamageResolver.powerMultiplier(175, CFG)),
                r3.getBonusDamage());

        // 6 件：canBreakImmune + 1000bp 穿透
        ElementalSnapshot s6 = s3.toBuilder()
                .resonanceCount(6).resonanceTier((byte) 2).effectivePenBp(1000).build();
        assertTrue(s6.canBreakImmune());
        ElementalDamageResult r6 = ElementalDamageResolver.resolve(s6, ElementCode.NEUTRAL,
                1000, e -> ElementalEffectiveness.IMMUNE, CFG);
        assertEquals(ElementalDamageResult.TAG_BREAK, r6.getBonusTag());
        assertEquals(0.25, r6.getMainMult(), 1e-9);

        // 9 件：+1500bp 克制倍率 → 1.5 + 0.15 = 1.65
        ElementalSnapshot s9 = s3.toBuilder()
                .resonanceCount(9).resonanceTier((byte) 3).effectiveWeakBonusBp(1500).build();
        ElementalDamageResult r9 = ElementalDamageResolver.resolve(s9, ElementCode.NEUTRAL,
                1000, e -> ElementalEffectiveness.WEAK, CFG);
        assertEquals(1.65, r9.getMainMult(), 1e-9);
        assertEquals(ElementalDamageResult.TAG_WEAK, r9.getMainTag());
    }
}
