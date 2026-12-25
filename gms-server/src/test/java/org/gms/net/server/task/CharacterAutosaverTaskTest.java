package org.gms.net.server.task;

import org.gms.client.Character;
import org.gms.config.GameConfig;
import org.gms.net.server.PlayerStorage;
import org.gms.net.server.world.World;
import org.gms.reincarnation.ReincarnationSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Timeout(40)
class CharacterAutosaverTaskTest {
    @Test
    void blockedWorldDoesNotSkipOtherWorldOrReenterItself() throws Exception {
        var first = onlinePlayer();
        var second = onlinePlayer();
        var offline = mock(Character.class);
        var saving = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var saves = new AtomicInteger();
        var completed = new AtomicInteger();
        doAnswer(call -> {
            if (saves.incrementAndGet() == 1) {
                saving.countDown();
                assertTrue(release.await(20, SECONDS));
            }
            return null;
        }).when(first).saveCharToDB(false);
        var worldA = new CharacterAutosaverTask(world(0, first), completed::incrementAndGet);
        var worldB = new CharacterAutosaverTask(world(1, second, offline), completed::incrementAndGet);
        try (var worker = Executors.newSingleThreadExecutor()) {
            var blocked = worker.submit(() -> runEnabled(worldA));
            try {
                assertTrue(saving.await(10, SECONDS));
                runEnabled(worldA);
                runEnabled(worldB);
                assertFalse(blocked.isDone());
                assertEquals(1, saves.get());
                assertEquals(1, completed.get());
                verify(second).saveCharToDB(false);
                verify(offline, never()).saveCharToDB(anyBoolean());
            } finally {
                release.countDown();
            }
            blocked.get(10, SECONDS);
        }
        assertEquals(2, completed.get());
        verify(first).saveCharToDB(false);
    }

    @Test
    void failuresDuringPlayerSaveAndSharedFlushBothReleaseTheGuard() {
        var first = onlinePlayer();
        doThrow(new IllegalStateException("player")).doNothing().when(first).saveCharToDB(false);
        var flushes = new AtomicInteger();
        var task = new CharacterAutosaverTask(world(0, first), () -> {
            if (flushes.incrementAndGet() == 1) throw new IllegalStateException("flush");
        });
        assertEquals("player", assertThrows(IllegalStateException.class, () -> runEnabled(task)).getMessage());
        assertEquals("flush", assertThrows(IllegalStateException.class, () -> runEnabled(task)).getMessage());
        runEnabled(task);
        verify(first, times(3)).saveCharToDB(false);
        assertEquals(2, flushes.get());
    }

    @Test
    void disabledAutosaveSkipsCharactersAndGlobalWork() {
        var world = mock(World.class);
        var finish = mock(Runnable.class);
        try (var config = mockStatic(GameConfig.class)) {
            config.when(() -> GameConfig.getServerBoolean("use_autosave")).thenReturn(false);
            new CharacterAutosaverTask(world, finish).run();
        }
        verifyNoInteractions(world, finish);
    }

    private static void runEnabled(CharacterAutosaverTask task) {
        // Mockito 静态替身仅在当前线程生效，工作线程单独配置，不触及在线服务或游戏数据。
        try (var config = mockStatic(GameConfig.class);
             var ignored = mockStatic(ReincarnationSupport.class)) {
            config.when(() -> GameConfig.getServerBoolean("use_autosave")).thenReturn(true);
            task.run();
        }
    }

    private static Character onlinePlayer() {
        var player = mock(Character.class);
        when(player.isLoggedIn()).thenReturn(true);
        return player;
    }

    private static World world(int id, Character... players) {
        var world = mock(World.class);
        var storage = mock(PlayerStorage.class);
        when(world.getId()).thenReturn(id);
        when(world.getPlayerStorage()).thenReturn(storage);
        when(storage.getAllCharacters()).thenReturn(List.of(players));
        return world;
    }
}
