package org.gms.client;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CannoneerTrainingTest {
    @Test
    void excludesSecondaryEffectsAndBothKindsOfHyperSkill() {
        int count = 0;
        for (int book : new int[]{501, 530, 531, 532}) {
            for (int index = 0; index < 10000; index++) {
                if (CannoneerTraining.ordinary(book * 10000 + index)) count++;
            }
        }
        assertEquals(34, count);
        for (int id : new int[]{5010004, 5011007, 5300007, 5311014, 5311015, 5310011, 5320043, 5320051, 5321054}) {
            assertFalse(CannoneerTraining.canSpend(0, id, i -> 99));
            assertFalse(CannoneerTraining.canSpend(id, 5321000, i -> 99));
        }
    }

    @Test
    void eachPrerequisiteCountsOnlyActualSpAfterRemoval() {
        for (int[] rule : new int[][]{{5300009, 5300005, 5}, {5311010, 5301001, 20},
                {5320009, 5300005, 10}, {5320008, 5301003, 20}, {5320007, 5311005, 20}}) {
            int to = rule[0], from = rule[1], rank = rule[2];
            assertFalse(CannoneerTraining.canSpend(0, to, id -> id == from ? rank - 1 : 0));
            assertTrue(CannoneerTraining.canSpend(0, to, id -> id == from ? rank : 0));
            var learned = Map.of(from, rank, to, 1);
            assertFalse(CannoneerTraining.canSpend(from, to, id -> learned.getOrDefault(id, 0)));
            assertFalse(CannoneerTraining.canSpend(from, 5321000, id -> learned.getOrDefault(id, 0)));
            assertTrue(CannoneerTraining.canSpend(from, 5321000, id -> id == from ? rank : 0));
        }
    }
}
