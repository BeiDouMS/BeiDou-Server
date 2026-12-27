package org.gms.client;

import org.gms.client.processor.stat.AssignSPProcessor;
import org.gms.constants.skills.Aran;
import org.gms.net.server.channel.handlers.AbstractDealDamageHandler.AttackInfo;
import org.gms.support.OfflineSkillContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.HashMap;
import java.util.Map;

import static org.gms.client.AranTraining.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class AranTrainingTest {
    private static Map<Integer, Skill> templates() {
        var skills = new HashMap<Integer, Skill>();
        VSkillPrerequisites.register(skills);
        AranTraining.register(skills);
        return skills;
    }

    @Test
    void smashHasNormalMeleeActionAndAllFifteenLevelEffects() {
        var skills = templates();
        Skill smash = skills.get(SMASH);
        assertEquals(15, smash.getMaxLevel());
        assertTrue(smash.getAction());
        assertEquals("粉碎震撼", SkillFactory.getSkillName(SMASH));
        assertFalse(SkillFactory.getSkillDesc(SMASH).isBlank());
        var attack = new AttackInfo();
        attack.skill = SMASH;
        attack.numAttacked = 6;
        attack.numDamage = 2;
        attack.display = 81;
        var player = mock(Character.class);
        when(player.getJob()).thenReturn(Job.ARAN1);
        assertNull(attack.getAttackEffect(player, smash));
        for (int rank = 1; rank <= 15; ++rank) {
            when(player.getSkillLevel(smash)).thenReturn((byte) rank);
            var effect = attack.getAttackEffect(player, smash);
            assertSame(smash.getBaseEffect(rank), effect);
            assertEquals(2 + rank / 5, effect.getMpCon());
            assertEquals(60 + 6 * rank, effect.getDamage());
            assertEquals(2, effect.getAttackCount());
            assertEquals(6, effect.getMobCount());
            assertEquals(new Rectangle(-200, -175, 230, 225), effect.calculateBoundingBox(new Point(), true));
            assertEquals(new Rectangle(-30, -175, 230, 225), effect.calculateBoundingBox(new Point(), false));
        }
        AranTraining.register(skills);
        assertSame(smash, skills.get(SMASH));
        skills.put(SMASH, new Skill(SMASH));
        AranTraining.register(skills);
        assertEquals(15, skills.get(SMASH).getMaxLevel());
    }

    @Test
    void exactStagesAndBasePrerequisitesOnly() {
        assertFalse(requirementsMet(2000, SMASH, id -> 0));
        assertFalse(requirementsMet(2110, RUSH, id -> id == COMBO ? 19 : 0));
        assertFalse(requirementsMet(2111, BEYOND_III, id -> id == BEYOND_II ? 20 : 0));
        assertFalse(requirementsMet(2112, HYPER, id -> 0));
        assertFalse(requirementsMet(2112, 21121016, id -> 0));
        assertFalse(requirementsMet(2112, 21121017, id -> 0));
        assertFalse(requirementsMet(2112, BEYOND_III, id -> id == Aran.OVER_SWING ? 30 : 0));
        assertFalse(governs(Aran.OVER_SWING));
        assertFalse(derived(Aran.OVER_SWING));
        int[][] gates = {{COMBO, SMASH, 15}, {BEYOND_I, COMBO, 1}, {RUSH, COMBO, 19},
                {BEYOND_II, BEYOND_I, 20}, {BEYOND_III, BEYOND_II, 20}, {MAXIMUM, RUSH, 20}};
        for (int[] gate : gates) {
            assertFalse(requirementsMet(2112, gate[0], id -> id == gate[1] ? gate[2] - 1 : 0));
            assertTrue(requirementsMet(2112, gate[0], id -> id == gate[1] ? gate[2] : 0));
        }
    }

    @Test
    void newCharacterSpendsExactly154PointsAcrossFourStagesWithoutLearningHiddenForms() {
        var skills = templates();
        var player = mock(Character.class);
        var c = mock(Client.class);
        int[] books = {154, 7};
        var learned = new HashMap<Integer, Integer>();
        when(c.getPlayer()).thenReturn(player);
        when(player.getRemainingSps()).thenReturn(books);
        when(player.learnedSkillRank(anyInt())).thenAnswer(i -> learned.getOrDefault(i.getArgument(0), 0));
        when(player.getSkillLevel(any(Skill.class))).thenReturn((byte) 60);
        when(player.getSkillExpiration(any(Skill.class))).thenReturn(-1L);
        doAnswer(i -> { books[(int) i.getArgument(1)] += (int) i.getArgument(0); return null; })
                .when(player).gainSp(anyInt(), anyInt(), anyBoolean());
        doAnswer(i -> {
            int id = ((Skill) i.getArgument(0)).getId();
            assertEquals(learned.getOrDefault(id, 0) + 1, (int) (byte) i.getArgument(1));
            assertEquals(fixedMastery(id) ? 30 : 0, (int) i.getArgument(2));
            learned.put(id, (int) (byte) i.getArgument(1));
            return null;
        }).when(player).changeSkillLevel(any(), anyByte(), anyInt(), eq(-1L));
        int[] ids = { SMASH, COMBO, BEYOND_I, RUSH, BEYOND_II, MAXIMUM, BEYOND_III };
        int[] caps = {15, 19, 20, 20, 20, 30, 30};
        Job[] jobs = {Job.ARAN1, Job.ARAN2, Job.ARAN2, Job.ARAN3, Job.ARAN3, Job.ARAN4, Job.ARAN4};
        try (var factory = mockStatic(SkillFactory.class)) {
            factory.when(() -> SkillFactory.getSkill(anyInt())).thenAnswer(i -> skills.get(i.getArgument(0)));
            for (int i = 0; i < ids.length; i++) {
                when(player.getJob()).thenReturn(jobs[i]);
                for (int lv = 1; lv <= caps[i]; ++lv) AssignSPProcessor.SPAssignAction(c, ids[i]);
                AssignSPProcessor.SPAssignAction(c, ids[i]);
                assertEquals(caps[i], learned.get(ids[i]).intValue());
            }
            for (int id : new int[]{21121016, 21121017}) AssignSPProcessor.SPAssignAction(c, id);
        }
        assertArrayEquals(new int[]{0, 7}, books);
        assertEquals(7, learned.size());
        assertFalse(learned.containsKey(Aran.OVER_SWING));
        assertFalse(learned.containsKey(HYPER));
        verify(player, times(154)).gainSp(-1, 0, false);
        verify(player, times(154)).changeSkillLevel(any(), anyByte(), anyInt(), anyLong());
    }

    @Test
    void explicitHyperClaimRequiresFourthJobAndLevel180AndCannotBecomeOrdinarySp() {
        var hyper = templates().get(HYPER);
        var player = mock(Character.class);
        var c = mock(Client.class);
        when(c.getPlayer()).thenReturn(player);
        when(player.getJob()).thenReturn(Job.ARAN3);
        when(player.getLevel()).thenReturn(180);
        assertFalse(claimHyper(player, hyper));
        when(player.getJob()).thenReturn(Job.ARAN4);
        when(player.getLevel()).thenReturn(179);
        assertFalse(claimHyper(player, null));
        assertFalse(claimHyper(player, new Skill(HYPER)));
        try (var factory = mockStatic(SkillFactory.class)) {
            factory.when(() -> SkillFactory.getSkill(HYPER)).thenReturn(hyper);
            AssignSPProcessor.SPAssignAction(c, HYPER);
            verify(player, never()).changeSkillLevel(any(), anyByte(), anyInt(), anyLong());
            when(player.getLevel()).thenReturn(180);
            when(player.learnedSkillRank(HYPER)).thenReturn(0, 1);
            AssignSPProcessor.SPAssignAction(c, HYPER);
            AssignSPProcessor.SPAssignAction(c, HYPER);
            verify(player).changeSkillLevel(hyper, (byte) 1, 1, -1L);
            verify(player, never()).gainSp(anyInt(), anyInt(), anyBoolean());
            verify(player, never()).getRemainingSps();
            verify(c, times(3)).unlockClient();
            assertFalse(AssignSPProcessor.canSPAssign(c, HYPER));
            assertFalse(AssignSPProcessor.canSPAssign(c, COMBO));
            assertTrue(AssignSPProcessor.canSPAssign(c, Aran.OVER_SWING));
        }
    }
}
