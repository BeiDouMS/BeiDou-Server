package org.gms.server;

import org.gms.client.BuffStat;
import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.provider.Data;
import org.gms.provider.wz.DataType;
import org.junit.jupiter.api.Test;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class VSkillCommonTest {
    private static Data common(Map<String, String> fields) {
        Data data = mock(Data.class);
        fields.forEach((name, expression) -> {
            Data child = mock(Data.class);
            when(child.getType()).thenReturn(DataType.STRING);
            when(child.getData()).thenReturn(expression);
            when(data.getChildByPath(name)).thenReturn(child);
        });
        return data;
    }

    @Test
    void activeHexaEvaluatesCostCooldownAndTargetsFromCommon() {
        var fields = common(Map.of("cooltimeMS", "360001-x", "mpCon", "25+x", "hpCon", "2*x",
                "mobCount", "3+d(x/10)", "bulletConsume", "2", "attackCount", "8"));
        var effect = StatEffect.loadVSkillEffectFromCommon(fields, 1141500, 30, false);
        assertEquals(360, effect.getCooldown());
        assertEquals(55, effect.getMpCon());
        assertEquals(6, effect.getMobCount());
        assertEquals(2, effect.getBulletConsume());
        assertEquals(8, effect.getAttackCount());
        var hero = mock(Character.class);
        when(hero.getJob()).thenReturn(Job.HERO);
        when(hero.isAlive()).thenReturn(true);
        when(hero.getBuffedValue(any(BuffStat.class))).thenReturn(null);
        when(hero.getHp()).thenReturn(61);
        when(hero.getMp()).thenReturn(54, 55, 55);
        assertFalse(effect.canPayVSkillCost(hero));
        assertTrue(effect.canPayVSkillCost(hero));
        when(hero.getHp()).thenReturn(60);
        assertFalse(effect.canPayVSkillCost(hero));
    }

    @Test
    void commonFieldsUseTheEffectiveFifthJobLevel() {
        var formula = common(Map.of("cooltime", "7-d(x/15)", "y", "50+d(x/2)", "damage", "580+23*x",
                "attackCount", "7", "mobCount", "10", "BulletCount", "2"));
        var effect = StatEffect.loadVSkillEffectFromCommon(formula, 400011079, 30, false);
        assertEquals(5, effect.getCooldown());
        assertEquals(65, effect.getY());
        assertEquals(1270, effect.getDamage());
        assertEquals(7, effect.getAttackCount());
        assertEquals(10, effect.getMobCount());
        assertEquals(2, effect.getBulletCount());
        assertEquals(6, StatEffect.loadVSkillEffectFromCommon(formula, 400011079, 29, false).getCooldown());
        var other = common(Map.of("cooltime", "120-2*x"));
        assertEquals(60, StatEffect.loadVSkillEffectFromCommon(other, 400051022, 30, false).getCooldown());
    }

    @Test
    void nativeCooldownFallsBackToWholeSecondsWhenOnlyMillisecondsArePresent() {
        var effect = StatEffect.loadVSkillEffectFromCommon(common(Map.of("cooltimeMS", "2500")), 400011131, 1, false);
        assertEquals(3, effect.getCooldown());

        effect.applySchemeFields(Map.of("cooldown", 7));
        assertEquals(7, effect.getCooldown());

        var subsecond = StatEffect.loadVSkillEffectFromCommon(common(Map.of("cooltimeMS", "300")), 400021047, 1, false);
        assertEquals(1, subsecond.getCooldown());

    }

    @Test
    void percentageManaOverridesFlatCostAndHpCannotBeSpentToZero() {
        Character hero = mock(Character.class);
        when(hero.getJob()).thenReturn(Job.HERO);
        when(hero.getBuffedValue(any(BuffStat.class))).thenReturn(null);
        when(hero.isAlive()).thenReturn(true);
        when(hero.getCurrentMaxMp()).thenReturn(50000);
        when(hero.getHp()).thenReturn(11, 11, 10);
        when(hero.getMp()).thenReturn(17499, 17500);
        var effect = StatEffect.loadVSkillEffectFromCommon(
                common(Map.of("mpRCon", "35", "mpCon", "1", "hpCon", "10")), 400041029, 1, false);
        assertFalse(effect.canPayVSkillCost(hero));
        assertTrue(effect.canPayVSkillCost(hero));
        assertFalse(effect.canPayVSkillCost(hero));
    }

    @Test
    void percentHealthPaysFromMaxHpWithoutMutatingTheTemplateOrKillingTheCaster() {
        var effect = StatEffect.loadVSkillEffectFromCommon(
                common(Map.of("hpRCon", "20", "hpCon", "100")), 400011010, 1, false);
        for (int hp : new int[]{750, 80, 1, 750}) {
            Character hero = mock(Character.class);
            when(hero.getCurrentMaxHp()).thenReturn(1000);
            when(hero.getHp()).thenReturn(hp);
            when(hero.isAlive()).thenReturn(true);
            int paid = Math.min(200, hp - 1);
            assertTrue(effect.canPayVSkillCost(hero));
            // 停在扣费提交处。此处用失败返回覆盖状态无变化，避免触发后续地图事件。
            assertFalse(effect.applyTo(hero));
            verify(hero).applyHpMpChange(paid, -paid, 0);
        }
        assertEquals(100, effect.getHpCon());
    }

    @Test
    void rangedVAttacksConsumeOnlyExplicitAmmoAndNeverUseTheHitCountAsCost() {
        var noAmmo = StatEffect.loadVSkillEffectFromCommon(
                common(Map.of("attackCount", "8", "bulletCount", "6")), 400031002, 1, false);
        assertEquals(8, noAmmo.getAttackCount());
        assertEquals(6, noAmmo.getBulletCount());
        assertEquals(0, noAmmo.getBulletConsume());
        var ammo = StatEffect.loadVSkillEffectFromCommon(
                common(Map.of("bulletCount", "5", "bulletConsume", "1")), 400051073, 1, false);
        assertEquals(1, ammo.getBulletConsume());
    }

    @Test
    void fifthJobIdsEndingIn1004DoNotBecomeLegacyMounts() {
        var common = common(Map.of("cooltime", "30", "cooltimeMS", "300"));
        assertEquals(30, StatEffect.loadVSkillEffectFromCommon(common, 400011131, 1, false).getCooldown());
        assertFalse(StatEffect.loadVSkillEffectFromCommon(common, 400001004, 1, false).isMonsterRiding());
        assertEquals(30, StatEffect.loadVSkillEffectFromCommon(common, 91000001, 1, false).getCooldown());
    }

    @Test
    void heroAttackRangeMirrorsOnlyTheDeclaredMainRectangle() {
        Data common = common(Map.of("attackCount", "14"));
        Data left = mock(Data.class);
        Data right = mock(Data.class);
        when(left.getData()).thenReturn(new Point(-690, -350));
        when(right.getData()).thenReturn(new Point(520, 190));
        when(common.getChildByPath("lt")).thenReturn(left);
        when(common.getChildByPath("rb")).thenReturn(right);
        var effect = StatEffect.loadVSkillEffectFromCommon(common, 400011027, 25, false);
        Point origin = new Point(-123, 455);
        Rectangle mob = new Rectangle(550, 266, 41, 37);
        assertTrue(effect.hasBoundingBox());
        assertTrue(effect.calculateBoundingBox(origin, false).intersects(mob));
        assertFalse(effect.calculateBoundingBox(origin, true).intersects(mob));
        assertFalse(effect.calculateBoundingBox(origin, false).contains(580, 303));
        assertEquals(14, effect.getAttackCount());
        when(right.getData()).thenReturn(new Point(-690, -350));
        assertFalse(StatEffect.loadVSkillEffectFromCommon(common, 400011027, 25, false).hasBoundingBox());
        assertFalse(StatEffect.loadVSkillEffectFromCommon(common, 91000001, 25, false).hasBoundingBox());
    }
}
