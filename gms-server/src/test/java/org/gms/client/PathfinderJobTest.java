package org.gms.client;

import org.gms.constants.game.GameConstants;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(OfflineGameContext.class)
class PathfinderJobTest {
    private static final int[] BOOKS = {301, 330, 331, 332};

    @Test
    void persistedNumbersRoundTripAndUseRegularArcherProgression() {
        Job[] jobs = {Job.PATHFINDER1, Job.PATHFINDER2, Job.PATHFINDER3, Job.PATHFINDER4};
        for (int i = 0; i < BOOKS.length; i++) {
            int id = BOOKS[i];
            Job job = Job.getById(id);
            assertSame(jobs[i], job);
            assertTrue(Job.isPathfinder(id));
            assertTrue(job.isA(Job.BOWMAN));
            assertSame(Job.BOWMAN, Job.getJobStyleInternal(id, (byte) 0x40));
            assertEquals(i + 1, GameConstants.getJobBranch(job));
            assertEquals(0, GameConstants.getSkillBook(id));
            assertFalse(GameConstants.hasSPTable(job));
            assertTrue(GameConstants.isInJobTree(1000, id));
            for (int k = 0; k < BOOKS.length; k++) {
                assertEquals(k <= i, job.isA(jobs[k]));
                assertEquals(k <= i, GameConstants.isInJobTree(BOOKS[k] * 10000 + 1000, id));
            }
        }
        assertFalse(Job.isPathfinder(302));
        assertFalse(Job.isPathfinder(329));
        assertFalse(Job.isPathfinder(333));
    }

    @Test
    void sharedEquipmentFamilyDoesNotMixSkillBooks() {
        for (int job : new int[]{300, 310, 311, 312, 320, 321, 322, 1300, 1312}) {
            assertFalse(Job.getById(job).isA(Job.PATHFINDER1));
            for (int id : BOOKS) {
                assertFalse(GameConstants.isInJobTree(id * 10000 + 1000, job));
                assertFalse(GameConstants.isInJobTree(job * 10000 + 1000, id));
            }
        }
        assertTrue(GameConstants.isInJobTree(3001004, 312));
        assertTrue(GameConstants.isInJobTree(3001004, 322));
    }
}
