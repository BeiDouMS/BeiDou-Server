package org.gms.client;

import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

@ExtendWith(OfflineGameContext.class)
class PathfinderAdvancementTest {
    @Test
    void originMustSurviveMapChangesAndOnlyTheMatchingOriginCanEnter() {
        Character player = Character.getDefault(mock(Client.class));
        player.setLevel(10);
        assertEquals(0, player.nextPathfinderJob());
        player.getAreaInfos().put((short) -28211, "cannoneer");
        assertEquals(0, player.nextPathfinderJob());
        player.getAreaInfos().clear();
        player.getAreaInfos().put((short) -28212, "pathfinder");
        player.setMapId(100000000);
        assertTrue(player.isPathfinderBeginner());
        assertFalse(player.isCannoneerBeginner());
        assertEquals(301, player.nextPathfinderJob());
        assertFalse(player.advancePathfinder(301)); // 当前连接没有绑定该角色
        player.changeJob(Job.BOWMAN);
        assertSame(Job.BEGINNER, player.getJob());
    }

    @Test
    void duplicateConfirmationsAndEarlyOrSkippedTiersCannotProgress() {
        Character player = Character.getDefault(mock(Client.class));
        player.getAreaInfos().put((short) -28212, "pathfinder");
        int[] jobs = {0, 301, 330, 331, 332};
        int[] levels = {10, 30, 70, 120};
        for (int stage = 0; stage < levels.length; stage++) {
            player.setJob(Job.getById(jobs[stage]));
            assertEquals(jobs[stage + 1], player.nextPathfinderJob());
            assertEquals(levels[stage], player.nextPathfinderLevel());
            player.setLevel(levels[stage] - 1);
            assertFalse(player.advancePathfinder(jobs[stage + 1]));
            player.setLevel(levels[stage]);
            for (int target : jobs) {
                if (target != jobs[stage + 1]) assertFalse(player.advancePathfinder(target));
            }
            assertEquals(jobs[stage], player.getJob().getId());
        }
        player.setJob(Job.PATHFINDER4);
        assertEquals(0, player.nextPathfinderJob());
        assertFalse(player.advancePathfinder(332));
    }
}
