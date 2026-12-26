package org.gms.net.server.handlers.login;

import org.gms.client.Job;
import org.gms.client.creator.CharacterFactoryRecipe;
import org.gms.client.creator.JobType;
import org.gms.constants.id.MapId;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(OfflineGameContext.class)
class CannoneerCreationTest {
    @Test
    void explicitClassicChoiceKeepsTheAdventurerAppearanceChecks() {
        for (int i = 0; i < 5; ++i) assertEquals(i, CreateCharHandler.appearanceJob(i));
        assertEquals(1, CreateCharHandler.appearanceJob(13));
        assertEquals(12, CreateCharHandler.appearanceJob(12));
        assertEquals(14, CreateCharHandler.appearanceJob(14));
        assertNull(JobType.fromPacketJob(13));
        assertSame(JobType.CANNONEER, JobType.fromPacketJob(100013));
    }

    @Test
    void sameMapAndJobAreNotEnoughToMarkAnotherBeginner() {
        CharacterFactoryRecipe recipe = new CharacterFactoryRecipe(JobType.CANNONEER, 0, 0, 0, 1302000);
        assertTrue(recipe.isCannoneerStart());
        assertSame(Job.BEGINNER, recipe.getJob());
        assertEquals(1, recipe.getLevel());
        assertEquals(MapId.MUSHROOM_TOWN, recipe.getMap());
        CharacterFactoryRecipe normal = new CharacterFactoryRecipe(Job.BEGINNER, 1, recipe.getMap(), 0, 0, 0, 1302000);
        assertFalse(normal.isCannoneerStart());
    }
}
