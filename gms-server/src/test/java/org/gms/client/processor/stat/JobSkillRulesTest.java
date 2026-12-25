package org.gms.client.processor.stat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JobSkillRulesTest {
    @Test
    void dualBlade432CanLearnFromZeroWithoutChangingFourthJobWireFlag() {
        for (int id : new int[]{4320008, 4321006, 4321002, 4320005, 4321007}) {
            assertEquals(20, JobSkillRules.learningLimit(id, true, 20, 0));
            assertEquals(20, JobSkillRules.learningLimit(id, true, 20, 10));
            assertEquals(0, JobSkillRules.learningLimit(id, true, 0, 10));
        }
        assertEquals(0, JobSkillRules.learningLimit(4121001, true, 30, 0));
        assertEquals(10, JobSkillRules.learningLimit(22171003, true, 30, 10));
        assertEquals(30, JobSkillRules.learningLimit(4341002, false, 30, 0));
    }

    @Test
    void loginAndAdvancementShowOnlyUnlockedPointsAndNeverChangeStorage() {
        int[] saved = {1,2,3,4,5,6,7,8,9,10};
        int[] original = saved.clone();
        assertArrayEquals(new int[]{1,0,0,0,0,0,0,0,0,0}, JobSkillRules.visibleBooks(2200,saved,false));
        assertArrayEquals(new int[]{3,0,0,0,0,0,0,0,0,0}, JobSkillRules.visibleBooks(2210,saved,false));
        assertArrayEquals(new int[]{3,0,12,0,0,0,0,0,0,0}, JobSkillRules.visibleBooks(2213,saved,false));
        assertArrayEquals(new int[]{3,0,12,0,0,21,0,0,19,0}, JobSkillRules.visibleBooks(2218,saved,false));
        assertArrayEquals(original,saved);
        assertArrayEquals(original,JobSkillRules.visibleBooks(2218,saved,true));
        assertArrayEquals(original,JobSkillRules.visibleBooks(432,saved,false));
    }

    @Test
    void spendOneRealSlotAndRefreshAfterEveryLevel() {
        int[] display = {0,0,2,2,2,5,5,5,8,8};
        for (int book=0; book<10; book++) {
            int job = book==0 ? 2200 : 2209+book;
            int[] saved = new int[10];
            saved[book] += 3;
            for (int i=3; i>0; --i) {
                assertEquals(i, JobSkillRules.visibleBooks(job,saved,false)[display[book]]);
                int debit = JobSkillRules.debitBook(job,display[book],saved,false);
                assertEquals(book,debit);
                if (display[book]!=book) assertEquals(-1, JobSkillRules.debitBook(job,book,saved,false));
                saved[debit]--;
            }
            assertArrayEquals(new int[10],JobSkillRules.visibleBooks(job,saved,false));
            assertEquals(-1,JobSkillRules.debitBook(job,display[book],saved,false));
        }
    }

    @Test
    void isolatedNativePagesAndPreviousAndFutureJobsCannotSpendEachOthersPoints() {
        int[] saved = {0,0,0,0,3,0,0,0,0,9};
        assertEquals(-1,JobSkillRules.debitBook(2212,2,saved,false));
        assertEquals(-1,JobSkillRules.debitBook(2213,5,saved,false));
        assertEquals(-1,JobSkillRules.debitBook(2213,2,saved,true));
        assertEquals(4,JobSkillRules.debitBook(2213,4,saved,true));
        assertEquals(4,JobSkillRules.debitBook(2213,2,saved,false));
        assertEquals(-1,JobSkillRules.debitBook(2217,8,saved,false));
        assertEquals(-1,JobSkillRules.debitBook(2218,10,saved,false));
        assertEquals(0,JobSkillRules.debitBook(432,0,new int[]{1},false));
    }

    @Test
    void unsignedByteLimitNeverLosesOrDuplicatesSavedPoints() {
        int[] saved = {0,0,0,0,0,0,0,0,255,2};
        for (int i=257; i>0; i--) {
            assertEquals(Math.min(i,255),JobSkillRules.visibleBooks(2218,saved,false)[8]);
            int debit = JobSkillRules.debitBook(2218,8,saved,false);
            assertEquals(i>2 ? 8 : 9,debit);
            saved[debit]--;
        }
        assertEquals(-1,JobSkillRules.debitBook(2218,8,saved,false));
        saved[8] = saved[9] = Integer.MAX_VALUE;
        assertEquals(255,JobSkillRules.visibleBooks(2218,saved,false)[8]);
        assertEquals(Integer.MAX_VALUE,saved[9]);
        assertEquals(255,JobSkillRules.visibleBooks(2218,saved,true)[9]);
    }
}
