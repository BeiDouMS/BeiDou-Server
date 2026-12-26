package org.gms.client;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PathfinderTrainingTest {
    @Test
    void onlyTheOrdinaryVisibleSkillsSpendSp() {
        int count = 0;
        for (int book : new int[]{301, 330, 331, 332}) {
            for (int tail = 0; tail < 10000; tail++) {
                if (PathfinderTraining.ordinary(book * 10000 + tail)) count++;
            }
        }
        assertEquals(31, count);
        assertTrue(PathfinderTraining.ordinary(3011004));
        assertTrue(PathfinderTraining.ordinary(3301013));
        for (int id : PathfinderTraining.FIXED) assertFalse(PathfinderTraining.ordinary(id));
        for (int id : new int[]{3011006, 3301004, 3311003, 3321003, 3320025, 3321036, 3001004, 3341500}) {
            assertFalse(PathfinderTraining.canSpend(0, id, s -> 30));
            assertFalse(PathfinderTraining.canSpend(id, 3011004, s -> 30));
        }
        assertEquals(140, PathfinderTraining.unlockLevel(3321034));
        assertEquals(160, PathfinderTraining.unlockLevel(3321035));
        assertEquals(190, PathfinderTraining.unlockLevel(3321041));
        assertEquals(0, PathfinderTraining.unlockLevel(3321036));
        for (int id : PathfinderTraining.ACTIVE) assertFalse(PathfinderTraining.ordinary(id));
    }

    @Test
    void allPrerequisitesUseTheFinalRanksAfterReset() {
        Map<Integer, Integer> ranks = new HashMap<>();
        assertFalse(PathfinderTraining.canSpend(0, 3300002, s -> 19));
        assertTrue(PathfinderTraining.canSpend(0, 3300002, s -> 20));
        assertFalse(PathfinderTraining.canSpend(3011004, 3300002, s -> 20));
        assertFalse(PathfinderTraining.canSpend(3011004, 3011005, s -> 20));
        assertFalse(PathfinderTraining.canSpend(3300006, 3300011, s -> 5));
        ranks.put(3300002, 10);
        ranks.put(3310001, 10);
        ranks.put(3311002, 20);
        for (var source : ranks.keySet()) {
            int full = ranks.get(source);
            ranks.put(source, full - 1);
            assertFalse(PathfinderTraining.canSpend(0, 3320002, s -> ranks.getOrDefault(s, 0)));
            ranks.put(source, full);
            assertTrue(PathfinderTraining.canSpend(0, 3320002, s -> ranks.getOrDefault(s, 0)));
            assertFalse(PathfinderTraining.canSpend(source, 3320002, s -> ranks.getOrDefault(s, 0)));
        }
    }
}
