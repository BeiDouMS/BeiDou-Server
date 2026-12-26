package org.gms.client;

import org.junit.jupiter.api.Test;

import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

class CannoneerHyperTest {
    @Test
    void activeAndPassiveSkillsUseTheirOwnLevelRequirements() {
        int[] levels = {140, 150, 180, 140, 165, 180, 150, 165, 190};
        for (int i = 0; i < levels.length; ++i) {
            int id = 5320043 + i;
            assertEquals(levels[i], CannoneerTraining.unlockLevel(id));
            assertFalse(CannoneerTraining.canChoose(id, levels[i] - 1, j -> 0));
            assertTrue(CannoneerTraining.canChoose(id, levels[i], j -> 0));
        }
        assertEquals(160, CannoneerTraining.unlockLevel(5321052));
        assertEquals(190, CannoneerTraining.unlockLevel(5321053));
        assertEquals(140, CannoneerTraining.unlockLevel(5321054));
        for (int id : CannoneerTraining.ACTIVE) assertFalse(CannoneerTraining.canChoose(id, 200, j -> 0));
    }

    @Test
    void savedChoicesSpendTheSameAllowanceAfterRelog() {
        var learned = new HashSet<Integer>();
        int[] levels = {140, 150, 165, 180, 190};
        int[] picks = {5320043, 5320044, 5320047, 5320048, 5320051};
        assertEquals(5, CannoneerTraining.remaining(260, id -> 0));
        for (int i = 0; i < levels.length; ++i) {
            assertEquals(0, CannoneerTraining.remaining(levels[i] - 1, id -> learned.contains(id) ? 1 : 0));
            assertTrue(CannoneerTraining.canChoose(picks[i], levels[i], id -> learned.contains(id) ? 1 : 0));
            learned.add(picks[i]);
            assertFalse(CannoneerTraining.canChoose(picks[i], 260, id -> learned.contains(id) ? 1 : 0));
        }
        assertEquals(0, CannoneerTraining.remaining(260, id -> learned.contains(id) ? 1 : 0));
        assertFalse(CannoneerTraining.canChoose(5320046, 260, id -> learned.contains(id) ? 1 : 0));
    }
}
