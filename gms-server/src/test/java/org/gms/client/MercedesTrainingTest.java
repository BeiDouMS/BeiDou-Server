package org.gms.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MercedesTrainingTest {
    @Test
    void bothShotsAndJumpUseOrdinaryPointsButOnlyShotsUseAttackPackets() {
        for (int skill : new int[]{23001000, 23001002, 23101000}) {
            assertTrue(MercedesTraining.canSpend(0, skill, id -> 0));
            assertEquals(skill != 23001002, MercedesTraining.ranged(skill));
        }
        assertFalse(MercedesTraining.ranged(23101001));
        assertFalse(MercedesTraining.ranged(23100006));
    }

    @Test
    void distinguishAllOrdinaryEntriesFromHiddenFixedAndHyper() {
        int count = 0;
        for (int book : new int[]{2300, 2310, 2311, 2312}) {
            for (int code = 0; code < 10000; code++) {
                if (MercedesTraining.ordinary(book * 10000 + code)) ++count;
            }
        }
        assertEquals(31, count);
        assertFalse(MercedesTraining.ordinary(23101007));
        assertFalse(MercedesTraining.ordinary(23111010));
        assertFalse(MercedesTraining.ordinary(23121014));
        for (int hyper : MercedesTraining.ACTIVE) assertFalse(MercedesTraining.ordinary(hyper));
        assertEquals(140, MercedesTraining.unlockLevel(23121054));
        assertEquals(160, MercedesTraining.unlockLevel(23121052));
        assertEquals(190, MercedesTraining.unlockLevel(23121053));
    }

    @Test
    void allNineRequirementsApplyToBothAssignmentAndRemoval() {
        for (int[] row : new int[][]{
                {23100004, 23101001, 1}, {23100009, 23100005, 5}, {23100006, 23100005, 3},
                {23121000, 23111000, 20}, {23121002, 23111001, 10}, {23121004, 23110004, 5},
                {23120013, 23111000, 20}, {23120009, 23100005, 10}, {23120012, 23100006, 20}}) {
            assertFalse(MercedesTraining.canSpend(0, row[0], id -> row[2] - 1));
            assertTrue(MercedesTraining.canSpend(0, row[0], id -> row[2]));
            assertFalse(MercedesTraining.canSpend(row[1], row[0], id -> row[2]));
            assertFalse(MercedesTraining.canSpend(row[1], 23121003, id -> id == row[1] ? row[2] : id == row[0] ? 1 : 0));
        }
        assertFalse(MercedesTraining.canSpend(23121052, 23121000, id -> 30));
        assertFalse(MercedesTraining.canSpend(0, 23121014, id -> 30));
    }
}
