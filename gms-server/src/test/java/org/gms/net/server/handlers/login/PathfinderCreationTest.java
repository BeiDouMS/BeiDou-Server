package org.gms.net.server.handlers.login;

import org.gms.client.Job;
import org.gms.client.PathfinderTraining;
import org.gms.client.creator.CharacterFactoryRecipe;
import org.gms.client.creator.JobType;
import org.gms.constants.id.MapId;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(OfflineGameContext.class)
class PathfinderCreationTest {
    @Test
    void explicitClassicTypeKeepsTheAdventurerPoolAndSavesItsOwnRoute() {
        assertEquals(1, CreateCharHandler.appearanceJob(22));
        assertNull(JobType.fromPacketJob(22));
        assertSame(JobType.PATHFINDER, JobType.fromPacketJob(100022));
        assertEquals(22, JobType.PATHFINDER.getType());
        var start = new CharacterFactoryRecipe(JobType.PATHFINDER, 0, 0, 0, 1302000);
        assertSame(Job.BEGINNER, start.getJob());
        assertEquals(MapId.MUSHROOM_TOWN, start.getMap());
        assertEquals(1, start.getLevel());
        assertTrue(start.isPathfinderStart());
        assertFalse(start.isCannoneerStart());
        for (var other : new JobType[]{JobType.ADVENTURER, JobType.CANNONEER, JobType.DUAL_BLADE}) {
            assertFalse(new CharacterFactoryRecipe(other, 0, 0, 0, 1302000).isPathfinderStart());
        }
    }

    @Test
    void missingOrIncompleteBooksAndEitherMissingItemCloseTheRoute() {
        var levels = Map.of(3011004, 20, 3300002, 10, 3311002, 20, 3320002, 20);
        assertTrue(PathfinderTraining.ready(levels::get, id -> id == 1592000 || id == 1353700));
        for (int missing : levels.keySet()) {
            assertFalse(PathfinderTraining.ready(id -> id == missing ? 0 : levels.get(id), id -> true));
        }
        assertFalse(PathfinderTraining.ready(levels::get, id -> id != 1592000));
        assertFalse(PathfinderTraining.ready(levels::get, id -> id != 1353700));
    }
}
