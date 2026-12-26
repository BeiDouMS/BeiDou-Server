package org.gms.client;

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
class PathfinderSkillUseTest {
    @Test
    void delugeRechecksLearnedRankCostHitCountsAndBothHands() {
        Character player = mock(Character.class);
        var worn = mock(Inventory.class);
        var bow = mock(Item.class);
        var relic = mock(Item.class);
        var effect = mock(StatEffect.class);
        Skill template = new Skill(3011004);
        template.addLevelEffect(effect);
        when(bow.getItemId()).thenReturn(1592000);
        when(relic.getItemId()).thenReturn(1353700);
        when(worn.getItem((short) -11)).thenReturn(bow);
        when(worn.getItem((short) -10)).thenReturn(relic);
        when(player.getInventory(InventoryType.EQUIPPED)).thenReturn(worn);
        when(player.getJob()).thenReturn(Job.PATHFINDER1);
        when(player.learnedSkillRank(3011004)).thenReturn(1);
        when(effect.getMobCount(player)).thenReturn(4);
        when(effect.getAttackCount(player)).thenReturn(4);
        when(effect.canPayVSkillCost(player)).thenReturn(true);
        var attack = new AbstractDealDamageHandler.AttackInfo();
        attack.skill = 3011004;
        attack.ranged = true;
        attack.numAttacked = 4;
        attack.numDamage = 4;
        assertSame(effect, attack.getAttackEffect(player, template));
        attack.ranged = false;
        assertNull(attack.getAttackEffect(player, template));
        attack.ranged = true;
        attack.numDamage = 5;
        assertNull(attack.getAttackEffect(player, template));
        attack.numDamage = 4;
        attack.numAttacked = 5;
        assertNull(attack.getAttackEffect(player, template));
        attack.numAttacked = 1;
        when(effect.canPayVSkillCost(player)).thenReturn(false);
        assertNull(attack.getAttackEffect(player, template));
        when(effect.canPayVSkillCost(player)).thenReturn(true);
        when(player.getJob()).thenReturn(Job.BOWMASTER);
        assertNull(attack.getAttackEffect(player, template));
        when(player.getJob()).thenReturn(Job.PATHFINDER4);
        assertSame(effect, attack.getAttackEffect(player, template));
        when(player.learnedSkillRank(3011004)).thenReturn(0);
        assertNull(attack.getAttackEffect(player, template));
        when(player.learnedSkillRank(3011004)).thenReturn(1);
        when(bow.getItemId()).thenReturn(1452000);
        assertNull(attack.getAttackEffect(player, template));
        when(bow.getItemId()).thenReturn(1592000);
        when(worn.getItem((short) -10)).thenReturn(null);
        assertNull(attack.getAttackEffect(player, template));
    }
}
