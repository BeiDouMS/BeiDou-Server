package org.gms.client;

import org.gms.client.processor.stat.AssignSPProcessor;
import org.gms.server.life.Element;
import org.gms.support.OfflineSkillContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.HashMap;
import java.util.Map;

import static org.gms.client.NightWalkerTraining.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class NightWalkerTrainingTest {
    private static final Map<Integer, Integer> CAPS = Map.of(ELEMENT, 10, DARK_I, 10, DARK_II, 10, BAT_I, 20, BAT_II, 20);

    @Test
    void fiveRealTemplatesSeventyEffectsAndNoDuplicateSummon() {
        var skills = new HashMap<Integer, Skill>();
        register(skills);
        assertEquals(CAPS.keySet(), skills.keySet());
        for (var entry : skills.entrySet()) {
            int id = entry.getKey();
            Skill skill = entry.getValue();
            assertEquals(CAPS.get(id).intValue(), skill.getMaxLevel());
            assertEquals(Element.DARKNESS, skill.getElement());
            assertFalse(skill.isFourthJob());
            assertFalse(skill.getAction());
            assertFalse(SkillFactory.getSkillName(id).isBlank());
            assertFalse(SkillFactory.getSkillDesc(id).isBlank());
            for (int lv = 1; lv <= skill.getMaxLevel(); ++lv) {
                var effect = skill.getBaseEffect(lv);
                assertEquals(id, effect.getSourceId());
                assertEquals(lv, effect.getLevel());
                assertTrue(effect.getStatups().isEmpty());
                if (id == BAT_I) assertEquals(40 + 4 * lv, effect.getDamage());
                if (id == BAT_II) assertEquals(50 + 5 * lv, effect.getDamage());
                if (id == ELEMENT) assertEquals((lv + 2) / 3, effect.getY());
            }
        }
        var before = Map.copyOf(skills);
        register(skills);
        assertEquals(before, skills);
        var installed = new Skill(BAT_I);
        installed.addLevelEffect(skills.get(BAT_I).getEffect(1));
        skills.put(BAT_I, installed);
        register(skills);
        assertSame(installed, skills.get(BAT_I));
    }

    @Test
    void everyPrerequisiteUsesPostResetRanksAndExactJobStage() {
        int[][] links = {{14001005, ELEMENT, 1}, {DARK_I, ELEMENT, 10}, {BAT_I, 14001005, 20},
                {DARK_II, DARK_I, 10}, {BAT_II, BAT_I, 20}, {DARK_III, DARK_II, 10}, {BAT_III, BAT_II, 20}};
        for (var link : links) {
            int to = link[0], from = link[1], min = link[2], job = to / 10000;
            assertFalse(canSpend(job, 0, to, k -> k == from ? min - 1 : 0));
            assertTrue(canSpend(job, 0, to, k -> k == from ? min : 0));
            assertFalse(canSpend(job - 1, 0, to, k -> k == from ? min : 0));
            assertFalse(canSpend(412, 0, to, k -> k == from ? min : 0));
            assertFalse(canSpend(1412, from, to, k -> k == from ? min : 0));
            assertFalse(canSpend(1412, from, 14001004, k -> k == from ? min : k == to ? 1 : 0));
        }
        assertTrue(canSpend(1412, 0, ELEMENT, k -> 0));
        assertFalse(canSpend(1412, 0, ELEMENT, k -> 10));
    }

    @Test
    void assignmentSpendsOneRealPointOnTheSharedBookAndKeepsOldProgress() {
        var player = mock(Character.class);
        var c = mock(Client.class);
        when(c.getPlayer()).thenReturn(player);
        when(player.getJob()).thenReturn(Job.NIGHTWALKER4);
        int[] books = {1, 10};
        when(player.getRemainingSps()).thenReturn(books);
        var skills = new HashMap<Integer, Skill>();
        register(skills);
        var third = new Skill(BAT_III);
        for (int i = 0; i < 30; ++i) third.addLevelEffect(null);
        skills.put(BAT_III, third);
        var learned = new HashMap<Integer, Integer>();
        when(player.learnedSkillRank(anyInt())).thenAnswer(i -> learned.getOrDefault(i.getArgument(0), 0));
        when(player.getSkillLevel(any(Skill.class))).thenReturn((byte) 60);
        when(player.getSkillExpiration(any(Skill.class))).thenReturn(-1L);
        try (var factory = mockStatic(SkillFactory.class)) {
            factory.when(() -> SkillFactory.getSkill(anyInt())).thenAnswer(i -> skills.get(i.getArgument(0)));
            learned.put(BAT_III, 8);
            assertEquals(8, rank(player, BAT_III));
            assertEquals(0, rank(player, BAT_I));
            AssignSPProcessor.SPAssignAction(c, BAT_III);
            AssignSPProcessor.SPAssignAction(c, DARK_I);
            verify(player, never()).gainSp(anyInt(), anyInt(), anyBoolean());
            verify(player, never()).changeSkillLevel(any(), anyByte(), anyInt(), anyLong());
            learned.put(BAT_II, 20);
            AssignSPProcessor.SPAssignAction(c, BAT_III);
            verify(player).changeSkillLevel(third, (byte) 9, 30, -1L);
            learned.put(ELEMENT, 9);
            AssignSPProcessor.SPAssignAction(c, ELEMENT);
            verify(player).changeSkillLevel(skills.get(ELEMENT), (byte) 10, 0, -1L);
            learned.put(ELEMENT, 10);
            AssignSPProcessor.SPAssignAction(c, ELEMENT);
            books[0] = 0;
            AssignSPProcessor.SPAssignAction(c, DARK_I);
            verify(player, times(2)).gainSp(-1, 0, false);
            verify(player, times(2)).changeSkillLevel(any(), anyByte(), anyInt(), anyLong());
            verify(c, times(6)).unlockClient();
        }
    }
}
