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
            assertTrue(MercedesSkillUse.inRange(origin, left, List.of(far, near, center)));
            assertFalse(MercedesSkillUse.inRange(origin, !left, List.of(center)));
            assertFalse(MercedesSkillUse.inRange(origin, left, List.of(far, near)));
            assertFalse(MercedesSkillUse.inRange(origin, left, List.of(new Point(far.x + dx, 0))));
            assertFalse(MercedesSkillUse.inRange(origin, left, List.of(new Point(center.x, 31))));
            assertFalse(MercedesSkillUse.inRange(origin, left, List.of(new Point(center.x, -76))));
        }
    }

    @Test
    void dualShotRechecksLearnedRankCostHitCountsAndBothHands() {
        Character player = mock(Character.class);
        var worn = mock(Inventory.class);
        var bow = mock(Item.class);
        var arrow = mock(Item.class);
        var effect = mock(StatEffect.class);
        Skill template = new Skill(23001000);
        template.addLevelEffect(effect);
        when(bow.getItemId()).thenReturn(1522000);
        when(arrow.getItemId()).thenReturn(1352000);
        when(worn.getItem((short) -11)).thenReturn(bow);
        when(worn.getItem((short) -10)).thenReturn(arrow);
        when(player.getInventory(InventoryType.EQUIPPED)).thenReturn(worn);
        when(player.getJob()).thenReturn(Job.MERCEDES1);
        when(player.learnedSkillRank(23001000)).thenReturn(1);
        when(effect.getMobCount(player)).thenReturn(3);
        when(effect.getAttackCount(player)).thenReturn(3);
        when(effect.canPayVSkillCost(player)).thenReturn(true);
        var attack = new AbstractDealDamageHandler.AttackInfo();
        attack.skill = 23001000;
        attack.ranged = true;
        attack.numAttacked = 3;
        attack.numDamage = 3;
        assertSame(effect, attack.getAttackEffect(player, template));
        attack.ranged = false;
        assertNull(attack.getAttackEffect(player, template));
        attack.ranged = true;
        attack.numDamage = 4;
        assertNull(attack.getAttackEffect(player, template));
        attack.numDamage = 3;
        attack.numAttacked = 4;
        assertNull(attack.getAttackEffect(player, template));
        attack.numAttacked = 1;
        when(effect.canPayVSkillCost(player)).thenReturn(false);
        assertNull(attack.getAttackEffect(player, template));
        when(effect.canPayVSkillCost(player)).thenReturn(true);
        when(player.getJob()).thenReturn(Job.BOWMASTER);
        assertNull(attack.getAttackEffect(player, template));
        when(player.getJob()).thenReturn(Job.MERCEDES4);
        assertSame(effect, attack.getAttackEffect(player, template));
        when(player.learnedSkillRank(23001000)).thenReturn(0);
        assertNull(attack.getAttackEffect(player, template));
        when(player.learnedSkillRank(23001000)).thenReturn(1);
        when(bow.getItemId()).thenReturn(1452000);
        assertNull(attack.getAttackEffect(player, template));
        when(bow.getItemId()).thenReturn(1522000);
        when(worn.getItem((short) -10)).thenReturn(null);
        assertNull(attack.getAttackEffect(player, template));
    }
}
