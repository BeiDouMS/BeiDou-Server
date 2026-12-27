package org.gms.net.server.handlers.login;

import org.gms.client.Job;
import org.gms.client.MercedesTraining;
import org.gms.client.creator.CharacterFactoryRecipe;
import org.gms.client.creator.JobType;
import org.gms.constants.id.MapId;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(OfflineGameContext.class)
class MercedesCreationTest {
    @Test
    void classicAndModernShareTheSameExplicitBeginner() {
        assertEquals(1, CreateCharHandler.appearanceJob(5));
        assertNull(JobType.fromPacketJob(5));
        assertSame(JobType.WIND_ARCHER, JobType.fromPacketJob(100005));
        var start = new CharacterFactoryRecipe(JobType.getByType(5), 0, 0, 0, 1302000);
        assertSame(Job.WIND_ARCHER_BEGINNER, start.getJob());
        assertEquals(2002, start.getJob().getId());
        assertEquals(1, start.getLevel());
        assertEquals(MapId.MUSHROOM_TOWN, start.getMap());
        assertFalse(start.isPathfinderStart());
        assertFalse(start.isCannoneerStart());
    }

    @Test
    void rejectMissingLevelsAndMissingGear() {
        var levels = Map.of(23001000, 20, 23001002, 10, 23101000, 20, 23111000, 20, 23121000, 30);
        assertTrue(MercedesTraining.ready(levels::get, id -> id == 1522000 || id == 1352000));
        for (var missing : levels.keySet()) {
            assertFalse(MercedesTraining.ready(id -> id == missing ? 0 : levels.get(id), id -> true));
        }
        assertFalse(MercedesTraining.ready(levels::get, id -> id != 1522000));
        assertFalse(MercedesTraining.ready(levels::get, id -> id != 1352000));
    }
}
