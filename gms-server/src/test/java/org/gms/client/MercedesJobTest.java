package org.gms.client;

import org.gms.constants.game.GameConstants;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(OfflineGameContext.class)
class MercedesJobTest {
    @Test
    void fivePersistedIdsUseDistinctBeginnerBookAndOrdinarySp() {
        int[] route = {2002, 2300, 2310, 2311, 2312};
        for (int i = 0; i < route.length; ++i) {
            Job job = Job.getById(route[i]);
            assertEquals(route[i], job.getId());
            assertEquals(i, GameConstants.getJobBranch(job));
            assertFalse(GameConstants.hasSPTable(job));
            assertEquals(0, GameConstants.getSkillBook(job.getId()));
            assertEquals(i > 0, job.isA(Job.BOWMAN));
            if (i > 0) assertSame(Job.BOWMAN, Job.getJobStyleInternal(route[i], (byte) 0));
            for (int j = 0; j < route.length; ++j) {
                assertEquals(j <= i, job.isA(Job.getById(route[j])));
                assertEquals(j <= i, GameConstants.isInJobTree(route[j] * 10000 + 1000, route[i]));
            }
            for (int other : new int[]{0, 300, 301, 332, 1312, 2000, 2001, 2003, 2112, 2218, 2301, 2313}) {
                assertFalse(GameConstants.isInJobTree(other * 10000 + 1000, route[i]));
                assertFalse(GameConstants.isInJobTree(route[i] * 10000 + 1000, other));
            }
        }
        assertFalse(Job.WIND_ARCHER_BEGINNER.isA(Job.LEGEND));
        assertFalse(Job.PHANTOM.isA(Job.WIND_ARCHER_BEGINNER));
    }
}
