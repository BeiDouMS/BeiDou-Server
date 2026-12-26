package org.gms.client;

import org.gms.constants.game.GameConstants;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(OfflineGameContext.class)
class CannoneerJobTest {
    @Test
    void characterLoadAndSkillInheritanceMatchTheFourBooks() {
        Job[] path = {Job.BEGINNER, Job.CANNONEER1, Job.CANNONEER2, Job.CANNONEER3, Job.CANNONEER4};
        int[] ids = {0, 501, 530, 531, 532};
        for (int i = 1; i < ids.length; ++i) {
            Job job = Job.getById(ids[i]);
            assertSame(path[i], job);
            assertEquals(i, GameConstants.getJobBranch(job));
            assertFalse(GameConstants.hasSPTable(job));
            assertTrue(job.isA(Job.PIRATE));
            assertSame(Job.BRAWLER, Job.getJobStyleInternal(ids[i], (byte) 0x40));
            for (int j = 0; j < ids.length; ++j) {
                assertEquals(j <= i, GameConstants.isInJobTree(ids[j] * 10000 + 1000, ids[i]));
                if (j > 0) assertEquals(j <= i, job.isA(path[j]));
            }
            for (int other : new int[]{500, 510, 511, 512, 520, 521, 522}) {
                assertFalse(Job.getById(other).isA(Job.CANNONEER1));
                assertFalse(GameConstants.isInJobTree(other * 10000 + 1000, ids[i]));
                assertFalse(GameConstants.isInJobTree(ids[i] * 10000 + 1000, other));
                assertTrue(GameConstants.isInJobTree(5001003, other));
            }
        }
    }
}
