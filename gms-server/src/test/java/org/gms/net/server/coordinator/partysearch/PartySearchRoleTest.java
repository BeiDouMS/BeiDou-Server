package org.gms.net.server.coordinator.partysearch;

import org.gms.client.Character;
import org.gms.client.Job;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PartySearchRoleTest {
    @Test void loginAndLogoutHaveValidBucketsForEverySupportedJob() {
        var search = new PartySearchCoordinator();
        var player = mock(Character.class);
        when(player.getId()).thenReturn(41);
        for (Job job : Job.values()) {
            when(player.getJob()).thenReturn(job);
            assertDoesNotThrow(() -> {
                search.attachPlayer(player);
                search.detachPlayer(player);
                search.attachPlayer(player);
                search.updatePartySearchStorage();
                search.detachPlayer(player);
            }, job.name());
        }
    }

    @Test @SuppressWarnings("unchecked")
    void bladesShareTheExistingThiefBucketWithoutMovingOtherSearchBits() throws ReflectiveOperationException {
        var search = new PartySearchCoordinator();
        var storage = PartySearchCoordinator.class.getDeclaredField("storage");
        storage.setAccessible(true);
        var slots = (Map<Job, PartySearchStorage>) storage.get(search);
        assertNotNull(slots);
        for (int id = 430; id <= 434; id++) {
            var player = mock(Character.class);
            when(player.getId()).thenReturn(id);
            when(player.getJob()).thenReturn(Job.getById(id));
            search.attachPlayer(player);
            search.updatePartySearchStorage();
            assertSame(player, slots.get(Job.THIEF).getStorageList().getFirst().getPlayer());
            assertTrue(slots.get(Job.ASSASSIN).getStorageList().isEmpty());
            assertTrue(slots.get(Job.BANDIT).getStorageList().isEmpty());
            search.detachPlayer(player);
            assertTrue(slots.get(Job.THIEF).getStorageList().isEmpty());
        }
    }
}
