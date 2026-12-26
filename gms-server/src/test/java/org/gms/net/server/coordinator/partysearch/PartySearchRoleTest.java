package org.gms.net.server.coordinator.partysearch;

import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.provider.DataProvider;
import org.gms.provider.DataProviderFactory;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class PartySearchRoleTest {
    @BeforeAll
    static void offlineMapNeighbors() throws ClassNotFoundException {
        try (var providers = mockStatic(DataProviderFactory.class)) {
            DataProvider empty = mock(DataProvider.class);
            providers.when(() -> DataProviderFactory.getDataProvider(any())).thenReturn(empty);
            Class.forName(PartySearchCoordinator.class.getName());
        }
    }

    private static Character candidate(Job job) {
        var player = mock(Character.class);
        when(player.getJob()).thenReturn(job);
        when(player.getId()).thenReturn(12001);
        when(player.getLevel()).thenReturn(260);
        when(player.isLoggedInWorld()).thenReturn(true);
        return player;
    }

    private static Character find(PartySearchCoordinator search, int bit) throws ReflectiveOperationException {
        var leader = mock(Character.class);
        when(leader.getId()).thenReturn(12002);
        search.registerPartyLeader(leader, 250, 260, 1 << bit, 2);
        try {
            var select = PartySearchCoordinator.class.getDeclaredMethod("searchPlayer", Character.class);
            select.setAccessible(true);
            return (Character) select.invoke(search, leader);
        } finally {
            search.unregisterPartyLeader(leader);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {501, 530, 531, 532})
    void cannonUsesOnlyTheOriginalPirateBit(int job) throws ReflectiveOperationException {
        var search = new PartySearchCoordinator();
        var player = candidate(Job.getById(job));
        search.attachPlayer(player);
        search.updatePartySearchStorage();
        assertNull(find(search, 1));
        assertNull(find(search, 14));
        assertNull(find(search, 15));
        assertNull(find(search, 16));
        assertSame(player, find(search, 13));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void advanceAtLevel260CanDetachBeforeAndAfterQueueFlush(boolean flush) throws ReflectiveOperationException {
        var search = new PartySearchCoordinator();
        var player = candidate(Job.BEGINNER);
        search.attachPlayer(player);
        for (int job : new int[]{501, 530, 531, 532}) {
            if (flush) search.updatePartySearchStorage();
            search.detachPlayer(player);
            when(player.getJob()).thenReturn(Job.getById(job));
            search.attachPlayer(player);
        }
        search.updatePartySearchStorage();
        assertNull(find(search, 1));
        assertSame(player, find(search, 13));
        search.detachPlayer(player);
        search.updatePartySearchStorage();
        assertNull(find(search, 13));
    }

    @ParameterizedTest
    @ValueSource(ints = {550, 7500, 8900})
    void unregisteredBranchesHaveAnExistingFallback(int id) throws ReflectiveOperationException {
        var job = mock(Job.class);
        when(job.getId()).thenReturn(id);
        when(job.getJobNiche()).thenReturn(id / 100 % 10);
        var search = new PartySearchCoordinator();
        var player = candidate(job);
        search.attachPlayer(player);
        search.updatePartySearchStorage();
        assertSame(player, find(search, id == 8900 ? 1 : 13));
        search.detachPlayer(player);
    }

    @Test
    void missingJobDoesNotInterruptRemoval() {
        var search = new PartySearchCoordinator();
        var player = candidate(null);
        search.attachPlayer(player);
        search.updatePartySearchStorage();
        search.detachPlayer(player);
    }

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
