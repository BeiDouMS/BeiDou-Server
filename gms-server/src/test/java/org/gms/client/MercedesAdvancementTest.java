package org.gms.client;

import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

@ExtendWith(OfflineGameContext.class)
class MercedesAdvancementTest {
    @Test
    void ensureOriginalRouteLevelClientAndExactNextJob() {
        Character player = Character.getDefault(mock(Client.class));
        int[] jobs = {2002, 2300, 2310, 2311, 2312};
        int[] levels = {10, 30, 70, 120};
        assertFalse(player.advanceMercedes(2300));
        player.changeJob(Job.WIND_ARCHER_BEGINNER);
        assertSame(Job.BEGINNER, player.getJob());
        for (int stage = 0; stage < levels.length; stage++) {
            player.setJob(Job.getById(jobs[stage]));
            assertEquals(stage == 0, player.isBeginnerJob());
            assertFalse(player.isAran());
            assertEquals(jobs[stage + 1], player.nextMercedesJob());
            assertEquals(levels[stage], player.nextMercedesLevel());
            player.setLevel(levels[stage] - 1);
            assertFalse(player.advanceMercedes(jobs[stage + 1]));
            player.setLevel(levels[stage]);
            // 缺少活动连接时即使目标合法也不能确认。
            for (int target : jobs) assertFalse(player.advanceMercedes(target));
            player.changeJob(Job.BOWMAN);
            assertEquals(jobs[stage], player.getJob().getId());
        }
        player.setJob(Job.MERCEDES4);
        assertEquals(0, player.nextMercedesJob());
        player.changeJob(Job.WIND_ARCHER_BEGINNER);
        assertSame(Job.MERCEDES4, player.getJob());
    }
}
