package org.gms.client;

import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.model.pojo.SkillEntry;
import org.gms.net.server.channel.handlers.AbstractDealDamageHandler;
import org.gms.server.StatEffect;
import org.gms.service.VCoreCatalog;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class CannoneerSkillUseTest {
    private static Character player(int job, int weapon) {
        Character player = mock(Character.class);
        Inventory worn = mock(Inventory.class);
        Job currentJob = Job.getById(job);
        when(player.getJob()).thenReturn(currentJob);
        when(player.getInventory(InventoryType.EQUIPPED)).thenReturn(worn);
        if (weapon != 0) {
            Item item = mock(Item.class);
            when(item.getItemId()).thenReturn(weapon);
            when(worn.getItem((short) -11)).thenReturn(item);
        }
        return player;
    }

    private static Skill learned(Character player, int id) {
        Skill skill = new Skill(id);
        StatEffect effect = mock(StatEffect.class);
        when(effect.canPayVSkillCost(player)).thenReturn(true);
        skill.addLevelEffect(effect);
        when(player.getSkillLevel(id)).thenReturn(1);
        return skill;
    }

    @Test
    void attacksRequireTheRightBookAndRealWeapon() {
        for (int job : new int[]{501, 530, 531, 532}) {
            var player = player(job, 1532000);
            for (int book : new int[]{501, 530, 531, 532}) {
                Skill skill = learned(player, book * 10000 + 1000);
                assertEquals(job >= book ? 1 : 0, CannoneerSkillUse.attackLevel(player, skill, false));
                assertEquals(0, CannoneerSkillUse.attackLevel(player, skill, true));
            }
        }
        for (int weapon : new int[]{0, 1492000, 1702000}) {
            var player = player(532, weapon);
            Skill skill = learned(player, 5011000);
            assertEquals(0, CannoneerSkillUse.attackLevel(player, skill, false));
            assertEquals(0, CannoneerSkillUse.level(player, skill, false));
            assertEquals(1, CannoneerSkillUse.level(player, learned(player, 5301003), false));
        }
        var other = player(522, 1532000);
        assertEquals(0, CannoneerSkillUse.level(other, learned(other, 5011000), false));
        assertFalse(CannoneerSkillUse.handles(5001003));
        assertFalse(CannoneerSkillUse.handles(5221004));
        assertFalse(CannoneerSkillUse.handles(0));
    }

    @Test
    void passiveAndDependentFormsDoNotBecomeStandaloneCasts() {
        var player = player(532, 1532000);
        for (int id : new int[]{5010003, 5011007, 5300007, 5311002, 5311014, 5311015,
                5320013, 5320048, 400051039, 5341501, 5341503}) {
            var skill = learned(player, id);
            assertTrue(CannoneerSkillUse.handles(id));
            assertEquals(0, CannoneerSkillUse.level(player, skill, false));
            assertEquals(0, CannoneerSkillUse.attackLevel(player, skill, false));
        }
        for (int id : new int[]{5320007, 5320008, 5321003, 5321004, 5321052}) {
            var skill = learned(player, id);
            assertEquals(1, CannoneerSkillUse.level(player, skill, false));
            assertEquals(0, CannoneerSkillUse.attackLevel(player, skill, false));
        }
    }

    @Test
    void invalidCostsCooldownUnlearnedAndExpiredSkillsStopBeforeDamage() {
        var player = player(531, 1532000);
        int id = 5311013;
        Skill skill = learned(player, id);
        var attack = new AbstractDealDamageHandler.AttackInfo();
        attack.skill = id;
        assertSame(skill.getEffect(1), attack.getAttackEffect(player, skill));
        assertEquals(0, CannoneerSkillUse.attackLevel(player, null, false));
        assertEquals(0, CannoneerSkillUse.attackLevel(player, new Skill(id), false));
        when(player.skillIsCooling(id)).thenReturn(true, false);
        assertEquals(0, CannoneerSkillUse.attackLevel(player, skill, false));
        when(skill.getEffect(1).canPayVSkillCost(player)).thenReturn(false, true);
        assertEquals(0, CannoneerSkillUse.attackLevel(player, skill, false));
        assertEquals(1, CannoneerSkillUse.attackLevel(player, skill, false));
        when(player.getSkillExpiration(skill)).thenReturn(1L, -1L);
        assertNull(attack.getAttackEffect(player, skill));
        when(player.getSkillLevel(id)).thenReturn(0);
        assertNull(attack.getAttackEffect(player, skill));
    }

    @Test
    void fifthAndSixthContinueUsingTheirOwnGrantsAndTemplateBounds() {
        int[] fifth = VCoreCatalog.grantSkills(532);
        assertEquals(4, fifth.length);
        for (int[] skills : new int[][]{fifth, {5341500, 5341502}}) {
            for (int id : skills) {
                var player = player(532, 1532000);
                Skill skill = learned(player, id);
                when(player.getEditableSkills()).thenReturn(Map.of(skill, new SkillEntry((byte) 30, 30, -1)));
                when(player.getSkillLevel(id)).thenReturn(30, 0);
                assertEquals(0, CannoneerSkillUse.attackLevel(player, skill, false));
                assertEquals(1, CannoneerSkillUse.level(player, skill, false));
                assertEquals(0, CannoneerSkillUse.level(player, skill, false));
                var early = player(531, 1532000);
                assertEquals(0, CannoneerSkillUse.attackLevel(early, learned(early, id), false));
            }
        }
    }
}
