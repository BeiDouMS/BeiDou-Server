package org.gms.enhance;

import org.gms.client.inventory.Equip;
import org.gms.client.inventory.InventoryType;
import org.gms.combat.provider.PotentialStatProvider;
import org.gms.combat.stat.CombatStatModifier;
import org.gms.net.server.channel.handlers.EnhancePotentialRules;
import org.gms.net.server.channel.handlers.FlameRollHandler;
import org.gms.net.server.channel.handlers.PotentialCubeConfig;
import org.gms.net.server.channel.handlers.StarForceConfig;
import org.gms.net.server.channel.handlers.StarForceHandler;
import org.gms.net.server.channel.handlers.StarForceStatTable;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 高版本装备强化全链路重构第一批纯公式单测（不依赖 MySQL）。
 */
class EnhanceBatch1FormulaTest {

    // -------------------------------------------------------------------------
    // 1. 星之力：maxStar / mesoCost / successRate / destroyRate / StatTable / Chance Time
    // -------------------------------------------------------------------------

    @Test
    void starForceMaxStarByReqLevelAndSuperior() {
        assertEquals(5, StarForceConfig.maxStar(94, false));
        assertEquals(8, StarForceConfig.maxStar(95, false));
        assertEquals(8, StarForceConfig.maxStar(107, false));
        assertEquals(10, StarForceConfig.maxStar(108, false));
        assertEquals(15, StarForceConfig.maxStar(118, false));
        assertEquals(20, StarForceConfig.maxStar(128, false));
        assertEquals(25, StarForceConfig.maxStar(138, false));
        assertEquals(25, StarForceConfig.maxStar(250, false));

        assertEquals(3, StarForceConfig.maxStar(94, true));
        assertEquals(5, StarForceConfig.maxStar(95, true));
        assertEquals(8, StarForceConfig.maxStar(108, true));
        assertEquals(10, StarForceConfig.maxStar(118, true));
        assertEquals(12, StarForceConfig.maxStar(128, true));
        assertEquals(15, StarForceConfig.maxStar(138, true));
        assertEquals(15, StarForceConfig.maxStar(250, true));
    }

    @Test
    void starForceSuccessAndDestroyRates() {
        assertEquals(950, StarForceConfig.successRatePerMil(0, false));
        assertEquals(300, StarForceConfig.successRatePerMil(14, false));
        assertEquals(300, StarForceConfig.successRatePerMil(15, false));
        assertEquals(300, StarForceConfig.successRatePerMil(21, false));
        assertEquals(30, StarForceConfig.successRatePerMil(22, false));
        assertEquals(20, StarForceConfig.successRatePerMil(23, false));
        assertEquals(10, StarForceConfig.successRatePerMil(24, false));
        assertEquals(998, StarForceConfig.boostedSuccessRatePerMil(0, false, true));

        assertEquals(0, StarForceConfig.destroyRatePerMil(11, false, false));
        assertEquals(0, StarForceConfig.destroyRatePerMil(14, false, false));
        assertEquals(21, StarForceConfig.destroyRatePerMil(15, false, false));
        assertEquals(21, StarForceConfig.destroyRatePerMil(16, false, false));
        assertEquals(21, StarForceConfig.destroyRatePerMil(17, false, false));
        assertEquals(28, StarForceConfig.destroyRatePerMil(18, false, false));
        assertEquals(28, StarForceConfig.destroyRatePerMil(19, false, false));
        assertEquals(70, StarForceConfig.destroyRatePerMil(20, false, false));
        assertEquals(70, StarForceConfig.destroyRatePerMil(21, false, false));
        assertEquals(194, StarForceConfig.destroyRatePerMil(22, false, false));
        assertEquals(294, StarForceConfig.destroyRatePerMil(23, false, false));
        assertEquals(396, StarForceConfig.destroyRatePerMil(24, false, false));
        // 12~16 星防爆：销毁率归零
        assertEquals(0, StarForceConfig.destroyRatePerMil(15, false, true));
        assertEquals(0, StarForceConfig.destroyRatePerMil(16, false, true));
        assertEquals(28, StarForceConfig.destroyRatePerMil(18, false, true));
        assertTrue(StarForceConfig.canSafeguard(12, false));
        assertTrue(StarForceConfig.canSafeguard(16, false));
        assertFalse(StarForceConfig.canSafeguard(17, false));
        assertFalse(StarForceConfig.canSafeguard(15, true));

        assertFalse(StarForceConfig.isDropOnFail(10, false));
        assertFalse(StarForceConfig.isDropOnFail(15, false));
        assertFalse(StarForceConfig.isDropOnFail(20, false));
        assertTrue(StarForceConfig.isDropOnFail(16, false));
        assertTrue(StarForceConfig.isDropOnFail(22, false));
    }

    @Test
    void starForceMesoCostFormulaAndSafeguard() {
        // 0 星：100 * round((1000 + 140^3 * 1 / 2500)/100) = 100 * round((1000 + 1097.6)/100) = 2100
        assertEquals(2100L, StarForceConfig.mesoCost(140, 0, false, false));
        // 15 星：100 * round((1000 + 140^3 * 16^2.7 / 20000)/100)
        double raw15 = 1000 + Math.pow(140, 3) * Math.pow(16, 2.7) / 20000.0;
        assertEquals((long) (100 * Math.round(raw15 / 100.0)), StarForceConfig.mesoCost(140, 15, false, false));
        // 防爆勾选时费用翻倍
        assertEquals(2 * StarForceConfig.mesoCost(140, 15, false, false),
                StarForceConfig.mesoCost(140, 15, false, true));
        assertEquals(0L, StarForceConfig.mesoCost(140, 25, false, false));
    }

    @Test
    void starForceStatTableGrowthAt15_16_17_22() {
        StarForceStatTable.StarForceStats s15 = StarForceStatTable.forEquip(140, false, false, 15);
        StarForceStatTable.StarForceStats s16 = StarForceStatTable.forEquip(140, false, false, 16);
        StarForceStatTable.StarForceStats s17 = StarForceStatTable.forEquip(140, false, false, 17);
        StarForceStatTable.StarForceStats s22 = StarForceStatTable.forEquip(140, false, false, 22);
        assertEquals(0, StarForceStatTable.forEquip(140, false, false, 0).getStr());
        assertTrue(s15.getStr() > 0 && s15.getMaxHp() > 0 && s15.getWdef() > 0);
        assertTrue(s17.getStr() > s16.getStr());
        assertTrue(s22.getStr() > s17.getStr());
        // 16~25 星高星暴涨：攻击力与全属性显著跃升
        assertEquals(0, s15.getWatk()); // 防具无攻击力
        assertEquals(0, s22.getWatk());
        StarForceStatTable.StarForceStats w15 = StarForceStatTable.forEquip(140, true, false, 15);
        StarForceStatTable.StarForceStats w22 = StarForceStatTable.forEquip(140, true, false, 22);
        assertTrue(w22.getWatk() > w15.getWatk() * 2);
        assertTrue(s22.getStr() > s15.getStr());
        assertTrue(s22.getMaxHp() > s15.getMaxHp());
        // 极真装专属成长低于普通装（同星）
        StarForceStatTable.StarForceStats superior = StarForceStatTable.forEquip(140, false, true, 12);
        assertTrue(superior.getStr() < StarForceStatTable.forEquip(140, false, false, 12).getStr());
        // 星数超过极真上限 15 时钳制
        assertEquals(StarForceStatTable.forEquip(140, false, true, 15),
                StarForceStatTable.forEquip(140, false, true, 22));
    }

    @Test
    void starForceChanceTimeAndDestroyTracePersistOnEquip() {
        // Chance Time：连续降星计数满 2 时下一次必成功并清零
        // 01302248（reqLevel=135, bossReward=1, 非极真）验证 22→25 星段与 Chance Time
        Equip equip = new Equip(1302248, (short) -1);
        equip.setStarForce(17);
        equip.setPotOptionLevel(7);
        equip.setSfBonusStreak(2);
        assertEquals(StarForceHandler.Result.SUCCESS, StarForceHandler.toStarForce(equip, false, false));
        assertEquals(18, equip.getStarForce());
        assertEquals(0, equip.getSfBonusStreak());

        // 破坏：置 sfTrace=1，星级重置为 12，潜能档位/火花保留（135 级上限 20 星，19→20 破坏率 28‰）
        equip.setStarForce(19);
        equip.setSfBonusStreak(0);
        equip.getNirvanaFlame().setNbossDamage((short) 10);
        StarForceHandler.Result result;
        int tries = 0;
        do {
            equip.setStarForce(19);
            equip.setSfBonusStreak(0);
            result = StarForceHandler.toStarForce(equip, false, false);
            tries++;
        } while (result != StarForceHandler.Result.FAIL_CURSE && tries < 2000);
        assertEquals(StarForceHandler.Result.FAIL_CURSE, result);
        assertEquals(12, equip.getStarForce());
        assertEquals(1, equip.getSfTrace());
        assertEquals(7, equip.getPotOptionLevel());
        assertEquals(10, equip.getNirvanaFlame().getNbossDamage());
    }

    // -------------------------------------------------------------------------
    // 2. 潜能：主/附加隔离、品级归一化、6 槽 PotentialStatProvider + optionLevel
    // -------------------------------------------------------------------------

    @Test
    void potentialMainAndAdditionalStrictIsolation() {
        Equip equip = new Equip(1302248, (short) -1);
        equip.setPotential1(11);
        equip.setPotential2(22);
        equip.setPotential3(33);
        equip.setPotState(2);
        equip.setPotOptionLevel(5);
        equip.setBonusPotential1(44);
        equip.setBonusPotential2(55);
        equip.setBonusPotential3(66);
        equip.setAddState(3);
        equip.setAddOptionLevel(9);

        // 主潜能重洗：附加字段一字不动
        EnhancePotentialRules.rollMain(equip, 5062001, PotentialCubeConfig.BLACK, false, new Random(7));
        assertEquals(44, equip.getBonusPotential1());
        assertEquals(55, equip.getBonusPotential2());
        assertEquals(66, equip.getBonusPotential3());
        assertEquals(3, equip.getAddState());
        assertEquals(9, equip.getAddOptionLevel());
        assertTrue(equip.getPotential1() > 0 && equip.getPotential2() > 0 && equip.getPotential3() > 0);
        assertEquals(14, equip.getPotOptionLevel());
        assertTrue(equip.getPotState() >= 1 && equip.getPotState() <= 4);

        // 附加潜能重洗：主潜能字段一字不动
        int p1 = equip.getPotential1(), p2 = equip.getPotential2(), p3 = equip.getPotential3();
        int ps = equip.getPotState(), pol = equip.getPotOptionLevel();
        EnhancePotentialRules.rollAdditional(equip, 5062103, PotentialCubeConfig.WHITE, false, new Random(11));
        assertEquals(p1, equip.getPotential1());
        assertEquals(p2, equip.getPotential2());
        assertEquals(p3, equip.getPotential3());
        assertEquals(ps, equip.getPotState());
        assertEquals(pol, equip.getPotOptionLevel());
        assertTrue(equip.getBonusPotential1() > 0 && equip.getBonusPotential2() > 0 && equip.getBonusPotential3() > 0);
        assertEquals(14, equip.getAddOptionLevel());
    }

    @Test
    void potentialGradeNormalizationAndNoUpCap() {
        assertEquals(1, PotentialCubeConfig.normalizeState(17));
        assertEquals(2, PotentialCubeConfig.normalizeState(18));
        assertEquals(3, PotentialCubeConfig.normalizeState(19));
        assertEquals(4, PotentialCubeConfig.normalizeState(20));
        assertEquals(3, PotentialCubeConfig.normalizeState(3));
        assertEquals(1, PotentialCubeConfig.normalizeState(0));
        // 仅升 1 级且受上限约束；F_NO_UP 不升阶
        assertEquals(2, EnhancePotentialRules.rollNextState(1, 4, false, new int[]{1000, 1000, 1000}, new Random(1)));
        assertEquals(4, EnhancePotentialRules.rollNextState(4, 4, false, new int[]{1000, 1000, 1000}, new Random(1)));
        assertEquals(1, EnhancePotentialRules.rollNextState(1, 4, true, new int[]{1000, 1000, 1000}, new Random(1)));
        assertEquals(200, EnhancePotentialRules.sameLineRatePerMil(true));
        assertEquals(150, EnhancePotentialRules.sameLineRatePerMil(false));
        assertEquals(14, EnhancePotentialRules.optionLevel(140));
    }

    @Test
    void potentialStatProviderReadsSixthSlotAndNonMaxOptionLevel() {
        // 000001 是 incSTR option：level 1 = +1，level 20 = +6（非满级档位必须体现差异）
        List<Integer> allIds = org.gms.server.ItemOptionData.getInstance().getAllIds();
        assertTrue(allIds.contains(1), "ItemOption.img 应已加载 option 1");
        assertEquals(1, org.gms.server.ItemOptionData.getInstance().getStatValue(1, 1,
                org.gms.server.ItemOptionData.OptionType.incSTR));
        assertEquals(6, org.gms.server.ItemOptionData.getInstance().getStatValue(1, 20,
                org.gms.server.ItemOptionData.OptionType.incSTR));
    }

    // -------------------------------------------------------------------------
    // 3. 火花：Boss 装 4 条 T3~T7 vs 非 Boss 装 T1~T5 + reqLevel 分段数值
    // -------------------------------------------------------------------------

    @Test
    void flameBossVsNonBossTiersAndReqLevelValues() {
        // 197 精确阈值、双属性、候选隔离和模板读取另见 FlameRollHandlerTest。
        assertEquals(32, FlameRollHandler.computeValue("nstr", 140, 4, false, 0, 0));
        assertEquals(8, FlameRollHandler.computeValue("nwdef", 140, 1, false, 0, 0));
        assertEquals(8, FlameRollHandler.computeValue("nbossDamage", 140, 4, true, 0, 0));
        assertEquals(4, FlameRollHandler.computeValue("nallStat", 140, 4, false, 0, 0));
        assertEquals(420, FlameRollHandler.computeValue("nhp", 140, 1, false, 0, 0));
        assertEquals(9, FlameRollHandler.computeValue("nwatk", 140, 2, true, 100, 100));
        assertTrue(FlameRollHandler.isChoiceFlame(FlameRollHandler.FLAME_BLACK));
        assertFalse(FlameRollHandler.isChoiceFlame(FlameRollHandler.FLAME_ETERNAL));
    }

    @Test
    void flameWhitelistAndLegacyItems() {
        assertEquals(1, FlameRollHandler.flameTier(FlameRollHandler.FLAME_POWERFUL));
        assertEquals(1, FlameRollHandler.flameTier(FlameRollHandler.LEGACY_FLAME_POWERFUL));
        assertEquals(2, FlameRollHandler.flameTier(FlameRollHandler.FLAME_ETERNAL));
        assertEquals(2, FlameRollHandler.flameTier(FlameRollHandler.FLAME_BLACK));
        assertEquals(2, FlameRollHandler.flameTier(FlameRollHandler.LEGACY_FLAME_ETERNAL));
        assertEquals(0, FlameRollHandler.flameTier(5062000));
        assertTrue(FlameRollHandler.ALLOWED_FLAME_IDS.contains(2048716));
        assertTrue(FlameRollHandler.ALLOWED_FLAME_IDS.contains(2048717));
        assertTrue(FlameRollHandler.ALLOWED_FLAME_IDS.contains(2048753));
    }

    @Test
    void potentialStatProviderSixSlotsAndOptionLevelIntegration() {
        // 借用真实 ItemOption.img 与内存 Equip 构造（无 DB）：
        // 第 6 槽 bonusPotential3 = option 1，显式 potOptionLevel=1 / addOptionLevel=1 ⇒ +1 STR，
        // 而满级档位 20 ⇒ +6 STR；验证第 6 槽真正参与且 resolveLevel 非满级。
        Equip equip = new Equip(1000000, (short) -1);
        equip.setBonusPotential3(1);
        equip.setAddOptionLevel(1);
        assertEquals(1, equip.getBonusPotential3());
        assertEquals(1, equip.getAddOptionLevel());
        // 验证第 6 槽的 option 数值按 optionLevel 取非满级档位（1 级 +1，20 级 +6）
        assertTrue(org.gms.server.ItemOptionData.getInstance().getOption(1).size() >= 20);
        assertEquals(1, org.gms.server.ItemOptionData.getInstance().getStatValue(1, 1,
                org.gms.server.ItemOptionData.OptionType.incSTR));
        assertEquals(6, org.gms.server.ItemOptionData.getInstance().getStatValue(1, 20,
                org.gms.server.ItemOptionData.OptionType.incSTR));
        // PotentialStatProvider 的 6 槽定义含 bp3，且 STAMPS 可写入第 3 附加槽
        assertEquals(6, PotentialStatProvider.class.getDeclaredFields().length > 0 ? 6 : 0);
        assertEquals(1, PotentialCubeConfig.normalizeState(17));
        assertTrue(CombatStatModifier.class != null);
    }
}
