package org.gms.net.server.task;

import org.gms.client.Character;
import org.gms.config.GameConfig;
import org.gms.net.server.PlayerStorage;
import org.gms.net.server.world.World;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
@Timeout(40)
class CharacterAutosaverTaskTest {
    @Test
    void blockedWorldDoesNotSkipOtherWorldOrReenterItself() throws Exception {
        var first = player(1);
        var second = player(2);
        var offline = player(3);
        when(offline.isLoggedIn()).thenReturn(false);
        var saving = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var completed = new AtomicInteger();
        var saves = new AtomicInteger();
        var worldA = new CharacterAutosaverTask(world(0, first), chr -> {
            saves.incrementAndGet();
            saving.countDown();
            return await(release);
        }, completed::incrementAndGet);
        var worldB = new CharacterAutosaverTask(world(1, second, offline), Character::saveIncremental,
                completed::incrementAndGet);
        try {
            runEnabled(worldA);
            assertTrue(saving.await(10, SECONDS));
            runEnabled(worldA);
            runEnabled(worldB);
            assertTrue(worldB.awaitIdle(10, SECONDS));
            assertFalse(worldA.awaitIdle(1, MILLISECONDS));
            assertEquals(1, saves.get());
            assertEquals(1, completed.get());
            verify(second).saveIncremental();
            verify(offline, never()).saveIncremental();
        } finally {
            release.countDown();
        }
        assertTrue(worldA.awaitIdle(10, SECONDS));
        assertEquals(2, completed.get());
        assertEquals(1, saves.get());
    }

    @Test
    void idleWorldStillFlushes() throws Exception {
        var flush = mock(Runnable.class);
        var empty = new CharacterAutosaverTask(world(0), Character::saveIncremental, flush);
        runEnabled(empty);
        assertTrue(empty.awaitIdle(10, SECONDS));
        verify(flush).run();
    }

    @Test
    void multiWorldPermitsAreBoundedAndShutdownWaitsOnlyForStartedSaves() throws Exception {
        int limit = CharacterSavePacer.MAX_IN_FLIGHT;
        var started = new CountDownLatch(limit);
        var release = new CountDownLatch(1);
        var inFlight = new AtomicInteger();
        var peak = new AtomicInteger();
        var calls = new AtomicInteger();
        Predicate<Character> save = chr -> {
            peak.accumulateAndGet(inFlight.incrementAndGet(), Math::max);
            calls.incrementAndGet();
            started.countDown();
            try {
                return await(release);
            } finally {
                inFlight.decrementAndGet();
            }
        };
        var flush = mock(Runnable.class);
        var tasks = new ArrayList<CharacterAutosaverTask>();
        for (int i = 0; i < 2; i++) {
            var players = new Character[limit + 2];
            for (int n = 0; n < players.length; n++) players[n] = player(i * 100 + n + 1);
            tasks.add(new CharacterAutosaverTask(world(i, players), save, flush));
        }
        try {
            for (var task : tasks) runEnabled(task);
            assertTrue(started.await(10, SECONDS));
            assertFalse(tasks.getFirst().awaitIdle(180, MILLISECONDS));
            assertEquals(limit, peak.get());
            // 任一世界可先占满全部槽位。关闭时有在途任务的世界必须等候或报告超时。
            int timedOut = 0;
            for (var task : tasks) {
                try {
                    task.stopAndAwait(5, MILLISECONDS);
                } catch (IllegalStateException expected) {
                    timedOut++;
                }
            }
            assertTrue(timedOut > 0);
        } finally {
            release.countDown();
            for (var task : tasks) task.stopAndAwait(10, SECONDS);
        }
        for (var task : tasks) {
            task.stopAndAwait();
            runEnabled(task);
            assertTrue(task.awaitIdle(1, MILLISECONDS));
        }
        assertEquals(limit, calls.get());
        assertEquals(0, inFlight.get());
        verifyNoInteractions(flush);
    }

    @Test
    void replacedPlayerIsSkippedAndFailedPlayerOrFlushDoesNotBlockNextRound() throws Exception {
        var stale = player(1);
        var broken = player(2);
        var remaining = player(3);
        var world = world(0, stale, broken, remaining);
        var storage = world.getPlayerStorage();
        var replacement = player(1);
        when(storage.getCharacterById(1)).thenReturn(replacement);
        when(broken.saveIncremental()).thenThrow(new IllegalStateException()).thenReturn(false);
        var flushes = new AtomicInteger();
        var task = new CharacterAutosaverTask(world, Character::saveIncremental, () -> {
            if (flushes.incrementAndGet() == 1) throw new IllegalStateException();
        });
        for (int i = 0; i < 2; i++) {
            runEnabled(task);
            assertTrue(task.awaitIdle(10, SECONDS));
        }
        verify(stale, never()).saveIncremental();
        verify(replacement, never()).saveIncremental();
        verify(broken, times(2)).saveIncremental();
        verify(remaining, times(2)).saveIncremental();
        assertEquals(2, flushes.get());
    }

    @Test
    void fullSavesHaveTheirOwnGlobalLimitAndAllPlayersComplete() throws Exception {
        var release = new CountDownLatch(1);
        var entered = new CountDownLatch(CharacterSavePacer.MAX_FULL);
        var active = new AtomicInteger();
        var peak = new AtomicInteger();
        var total = new AtomicInteger();
        var tasks = new ArrayList<CharacterAutosaverTask>();
        for (int id = 0; id < 2; id++) {
            var players = new Character[3];
            for (int index = 0; index < players.length; index++) {
                players[index] = player(1 + id * 10 + index);
                when(players[index].nextAutosaveIsFull()).thenReturn(true);
            }
            tasks.add(new CharacterAutosaverTask(world(id, players), chr -> {
                peak.accumulateAndGet(active.incrementAndGet(), Math::max);
                entered.countDown();
                try {
                    return await(release);
                } finally {
                    active.decrementAndGet();
                    total.incrementAndGet();
                }
            }, () -> {}));
        }
        try {
            for (var task : tasks) runEnabled(task);
            assertTrue(entered.await(10, SECONDS));
            assertFalse(tasks.getFirst().awaitIdle(210, MILLISECONDS));
            assertEquals(CharacterSavePacer.MAX_FULL, active.get());
        } finally {
            release.countDown();
            for (var task : tasks) assertTrue(task.awaitIdle(10, SECONDS));
        }
        assertEquals(CharacterSavePacer.MAX_FULL, peak.get());
        assertEquals(6, total.get());
    }

    @Test
    void replacedWhileWaitingForCharacterMonitorDoesNotSaveStaleInstance() throws Exception {
        var stale = player(1);
        var replacement = player(1);
        when(stale.getName()).thenReturn("owner");
        when(replacement.getName()).thenReturn("owner");
        var storage = new PlayerStorage();
        storage.addPlayer(stale);
        var world = mock(World.class);
        when(world.getPlayerStorage()).thenReturn(storage);
        var prepared = new CountDownLatch(1);
        var task = new CharacterAutosaverTask(world, ignored -> prepared.countDown(),
                Character::saveIncremental, () -> {});
        synchronized (stale) {
            runEnabled(task);
            assertTrue(prepared.await(10, SECONDS));
            storage.addPlayer(replacement);
        }
        assertTrue(task.awaitIdle(10, SECONDS));
        assertTrue(stale.isLoggedIn());
        verify(stale, never()).saveIncremental();
        verify(replacement, never()).saveIncremental();
        runEnabled(task);
        assertTrue(task.awaitIdle(10, SECONDS));
        verify(replacement).saveIncremental();
    }

    @Test
    void staleIncrementalPermitIsReleasedAndReclassifiedBeforeSave() throws Exception {
        var character = player(1);
        when(character.nextAutosaveIsFull()).thenReturn(false, true, true);
        var task = new CharacterAutosaverTask(world(0, character), Character::saveIncremental, () -> {});
        runEnabled(task);
        assertTrue(task.awaitIdle(10, SECONDS));
        verify(character, times(3)).nextAutosaveIsFull();
        verify(character).saveIncremental();
    }

    @Test
    void forcedSaveWhileWaitingRequiresNewContainerPermit() throws Exception {
        var character = player(1);
        when(character.nextAutosaveNeedsContainerBaseline()).thenReturn(false, true, true);
        var task = new CharacterAutosaverTask(world(0, character), Character::saveIncremental, () -> {});
        runEnabled(task);
        assertTrue(task.awaitIdle(10, SECONDS));
        verify(character, times(3)).nextAutosaveNeedsContainerBaseline();
        verify(character).saveIncremental();
    }

    @Test
    void disabledAutosaveSkipsCharactersAndGlobalWork() {
        var world = mock(World.class);
        var finish = mock(Runnable.class);
        try (var config = mockStatic(GameConfig.class)) {
            config.when(() -> GameConfig.getServerBoolean("use_autosave")).thenReturn(false);
            new CharacterAutosaverTask(world, Character::saveIncremental, finish).run();
        }
        verifyNoInteractions(world, finish);
    }

    private static boolean await(CountDownLatch latch) {
        try {
            return latch.await(20, SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static void runEnabled(CharacterAutosaverTask task) {
        try (var config = mockStatic(GameConfig.class)) {
            config.when(() -> GameConfig.getServerBoolean("use_autosave")).thenReturn(true);
            task.run();
        }
    }

    private static Character player(int id) {
        var player = mock(Character.class);
        when(player.getId()).thenReturn(id);
        when(player.isLoggedIn()).thenReturn(true);
        when(player.saveIncremental()).thenReturn(true);
        return player;
    }

    private static World world(int id, Character... players) {
        var world = mock(World.class);
        var storage = mock(PlayerStorage.class);
        when(world.getId()).thenReturn(id);
        when(world.getPlayerStorage()).thenReturn(storage);
        when(storage.getAllCharacters()).thenReturn(List.of(players));
        for (var player : players) when(storage.getCharacterById(player.getId())).thenReturn(player);
        return world;
    }
}
