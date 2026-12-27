package org.gms.client;

import java.awt.Point;
import java.util.List;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.net.server.channel.handlers.AbstractDealDamageHandler;
import org.gms.server.StatEffect;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class MercedesSkillUseTest {
    @Test
    void shotUsesFacingRangeAndATargetCenteredBoxIndependentOfOidOrder() {
        var origin = new Point(250, 0);
        for (boolean left : new boolean[]{false, true}) {
            int dx = left ? -1 : 1;
            var near = new Point(250 + dx * 160, -75);
            var center = new Point(250 + dx * 280, 0);
            var far = new Point(250 + dx * 400, 30);
            assertTrue(MercedesSkillUse.inRange(MercedesTraining.SPEED_DUAL_SHOT, origin, left, List.of(far, near, center)));
            assertFalse(MercedesSkillUse.inRange(MercedesTraining.SPEED_DUAL_SHOT, origin, !left, List.of(center)));
            assertFalse(MercedesSkillUse.inRange(MercedesTraining.SPEED_DUAL_SHOT, origin, left, List.of(far, near)));
            assertFalse(MercedesSkillUse.inRange(MercedesTraining.SPEED_DUAL_SHOT, origin, left, List.of(new Point(far.x + dx, 0))));
            assertFalse(MercedesSkillUse.inRange(MercedesTraining.SPEED_DUAL_SHOT, origin, left, List.of(new Point(center.x, 31))));
            assertFalse(MercedesSkillUse.inRange(MercedesTraining.SPEED_DUAL_SHOT, origin, left, List.of(new Point(center.x, -76))));
        }
    }

    @Test
    void piercingAllowsIndependentHitsAcrossTheLaneButNoSplashOutsideIt() {
        var origin = new Point(250, -300);
        for (boolean left : new boolean[]{false, true}) {
            int dx = left ? -1 : 1;
            var points = List.of(origin, new Point(250 + dx * 80, -350), new Point(250 + dx * 160, -250),
                    new Point(250 + dx * 240, -301), new Point(250 + dx * 320, -320), new Point(250 + dx * 400, -300));
            assertTrue(MercedesSkillUse.inRange(23101000, origin, left, points));
            assertFalse(MercedesSkillUse.inRange(23001000, origin, left, points));
            assertFalse(MercedesSkillUse.inRange(23001002, origin, left, points));
            for (var invalid : List.of(new Point(250 - dx, -300), new Point(250 + dx * 401, -300),
                    new Point(250, -351), new Point(250, -249))) {
                assertFalse(MercedesSkillUse.inRange(23101000, origin, left, List.of(invalid)));
            }
        }
    }

    @Test
    void rangedAttacksRecheckLearnedRankCostHitCountsAndBothHands() {
        verifyShot(23001000, Job.MERCEDES1, 3, 3);
        verifyShot(23101000, Job.MERCEDES2, 6, 4);
    }

    private static void verifyShot(int id, Job firstJob, int targets, int lines) {
        Character player = mock(Character.class);
        var worn = mock(Inventory.class);
        var bow = mock(Item.class);
        var arrow = mock(Item.class);
        var effect = mock(StatEffect.class);
        Skill template = new Skill(id);
        template.addLevelEffect(effect);
        when(bow.getItemId()).thenReturn(1522000);
        when(arrow.getItemId()).thenReturn(1352000);
        when(worn.getItem((short) -11)).thenReturn(bow);
        when(worn.getItem((short) -10)).thenReturn(arrow);
        when(player.getInventory(InventoryType.EQUIPPED)).thenReturn(worn);
        when(player.getJob()).thenReturn(firstJob);
        when(player.learnedSkillRank(id)).thenReturn(1);
        when(effect.getMobCount(player)).thenReturn(targets);
        when(effect.getAttackCount(player)).thenReturn(lines);
        when(effect.canPayVSkillCost(player)).thenReturn(true);
        var attack = new AbstractDealDamageHandler.AttackInfo();
        attack.skill = id;
        attack.ranged = true;
        attack.numAttacked = targets;
        attack.numDamage = lines;
        assertSame(effect, attack.getAttackEffect(player, template));
        if (id == 23101000) {
            when(player.getJob()).thenReturn(Job.MERCEDES1);
            assertNull(attack.getAttackEffect(player, template));
            when(player.getJob()).thenReturn(firstJob);
        }
        when(player.getSkillExpiration(template)).thenReturn(1L);
        assertNull(attack.getAttackEffect(player, template));
        when(player.getSkillExpiration(template)).thenReturn(-1L);
        for (var status : List.of(Disease.STUN, Disease.SEAL)) {
            when(player.hasDisease(status)).thenReturn(true);
            assertNull(attack.getAttackEffect(player, template));
            when(player.hasDisease(status)).thenReturn(false);
        }
        when(player.isChangingMaps()).thenReturn(true);
        assertNull(attack.getAttackEffect(player, template));
        when(player.isChangingMaps()).thenReturn(false);
        when(effect.getBulletConsume()).thenReturn((short) 1);
        assertNull(attack.getAttackEffect(player, template));
        when(effect.getBulletConsume()).thenReturn((short) 0);
        attack.magic = true;
        assertNull(attack.getAttackEffect(player, template));
        attack.magic = false;
        attack.ranged = false;
        assertNull(attack.getAttackEffect(player, template));
        attack.ranged = true;
        attack.numDamage = lines + 1;
        assertNull(attack.getAttackEffect(player, template));
        attack.numDamage = lines;
        attack.numAttacked = targets + 1;
        assertNull(attack.getAttackEffect(player, template));
        attack.numAttacked = 1;
        when(effect.canPayVSkillCost(player)).thenReturn(false);
        assertNull(attack.getAttackEffect(player, template));
        when(effect.canPayVSkillCost(player)).thenReturn(true);
        when(player.getJob()).thenReturn(Job.BOWMASTER);
        assertNull(attack.getAttackEffect(player, template));
        when(player.getJob()).thenReturn(Job.MERCEDES4);
        assertSame(effect, attack.getAttackEffect(player, template));
        when(player.learnedSkillRank(id)).thenReturn(0);
        assertNull(attack.getAttackEffect(player, template));
        when(player.learnedSkillRank(id)).thenReturn(1);
        when(bow.getItemId()).thenReturn(1452000);
        assertNull(attack.getAttackEffect(player, template));
        when(bow.getItemId()).thenReturn(1522000);
        when(worn.getItem((short) -10)).thenReturn(null);
        assertNull(attack.getAttackEffect(player, template));
    }
}
