package org.gms.client.processor.stat;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Job;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.constants.skills.Aran;
import org.gms.support.OfflineSkillContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class AranSurgeSPTest {
    private static final int MAXIMUM = 21120003, RUSH = 21110016;

    private static Client client(Character player, int[] books) {
        var c = mock(Client.class);
        when(c.getPlayer()).thenReturn(player);
        when(player.getJob()).thenReturn(Job.ARAN4);
        when(player.getLevel()).thenReturn(120);
        when(player.getRemainingSps()).thenReturn(books);
        when(player.getSkillExpiration(any(Skill.class))).thenReturn(-1L);
        return c;
    }

    private static Skill template(int id, int levels) {
        var result = new Skill(id);
        for (int i = 0; i < levels; ++i) result.addLevelEffect(null);
        return result;
    }

    @Test
    void zeroMasteryNeedsActualPrerequisiteAndOneAvailablePoint() {
        var player = mock(Character.class);
        int[] books = {1, 5};
        var c = client(player, books);
        var surge = template(MAXIMUM, 30);
        when(player.getSkillLevel(any(Skill.class))).thenReturn((byte) 60);
        when(player.getSkillLevel(RUSH)).thenReturn(20);
        when(player.learnedSkillRank(RUSH)).thenReturn(19);
        try (var factory = mockStatic(SkillFactory.class)) {
            factory.when(() -> SkillFactory.getSkill(MAXIMUM)).thenReturn(surge);
            AssignSPProcessor.SPAssignAction(c, MAXIMUM);
            when(player.learnedSkillRank(RUSH)).thenReturn(20);
            books[0] = 0;
            AssignSPProcessor.SPAssignAction(c, MAXIMUM);
            verify(player, never()).gainSp(anyInt(), anyInt(), anyBoolean());
            verify(player, never()).changeSkillLevel(any(), anyByte(), anyInt(), anyLong());
            books[0] = 1;
            AssignSPProcessor.SPAssignAction(c, MAXIMUM);
            verify(player).gainSp(-1, 0, false);
            verify(player).changeSkillLevel(surge, (byte) 1, 30, -1L);
            verify(c, times(3)).unlockClient();
        }
    }

    @Test
    void higherRecordedMasteryIsPreservedButDoesNotExtendTheNativeCap() {
        var player = mock(Character.class);
        var c = client(player, new int[]{1});
        var surge = template(MAXIMUM, 40);
        when(player.getMasterLevel(surge)).thenReturn(40);
        when(player.learnedSkillRank(RUSH)).thenReturn(20);
        when(player.learnedSkillRank(MAXIMUM)).thenReturn(29, 30, -1);
        try (var factory = mockStatic(SkillFactory.class)) {
            factory.when(() -> SkillFactory.getSkill(MAXIMUM)).thenReturn(surge);
            for (int i = 0; i < 3; i++) AssignSPProcessor.SPAssignAction(c, MAXIMUM);
            verify(player).gainSp(-1, 0, false);
            verify(player).changeSkillLevel(surge, (byte) 30, 40, -1L);
        }
    }

    @Test
    void hiddenAndHyperNeverSpendOrdinarySpAndLegacyOverSwingIsUntouched() {
        var player = mock(Character.class);
        var c = client(player, new int[]{3});
        for (int id : new int[]{21121022, 21121016, 21121017, 21120064}) {
            assertFalse(AssignSPProcessor.canSPAssign(c, id));
            AssignSPProcessor.SPAssignAction(c, id);
        }
        assertTrue(AssignSPProcessor.canSPAssign(c, Aran.OVER_SWING));
        assertFalse(AssignSPProcessor.canSPAssign(c, Aran.HIDDEN_OVER_DOUBLE));
        assertFalse(AssignSPProcessor.canSPAssign(c, Aran.HIDDEN_OVER_TRIPLE));
        try (var factory = mockStatic(SkillFactory.class)) {
            var legacy = template(Aran.OVER_SWING, 30);
            factory.when(() -> SkillFactory.getSkill(Aran.OVER_SWING)).thenReturn(legacy);
            AssignSPProcessor.SPAssignAction(c, Aran.OVER_SWING);
        }
        verify(player, never()).gainSp(anyInt(), anyInt(), anyBoolean());
        verify(player, never()).changeSkillLevel(any(), anyByte(), anyInt(), anyLong());
    }
}
