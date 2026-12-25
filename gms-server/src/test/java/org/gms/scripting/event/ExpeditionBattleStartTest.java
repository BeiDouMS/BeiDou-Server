package org.gms.scripting.event;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.server.expeditions.Expedition;
import org.gms.server.expeditions.ExpeditionType;
import org.gms.util.Pair;
import org.junit.jupiter.api.Test;

import javax.script.Invocable;
import javax.script.ScriptException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.concurrent.locks.ReentrantLock;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class ExpeditionBattleStartTest {
    private static void set(EventManager manager, String name, Object value) throws ReflectiveOperationException {
        var field = EventManager.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(manager, value);
    }

    @Test
    void setupFailureReturnsFalseAndReleasesSameLobbyForNextAttempt() throws Exception {
        var iv = mock(Invocable.class);
        var leader = mock(Character.class);
        var client = mock(Client.class);
        var expedition = mock(Expedition.class);
        when(leader.getId()).thenReturn(42);
        when(leader.getClient()).thenReturn(client);
        when(client.getChannel()).thenReturn(2);
        when(expedition.getLeader()).thenReturn(leader);
        when(expedition.isRegistering()).thenReturn(true);
        when(expedition.getType()).thenReturn(ExpeditionType.CQ);
        when(iv.invokeFunction("setup", 2)).thenThrow(new ScriptException("failed setup")).thenReturn(null);
        // Channel 静态初始化需要完整 Spring 容器。绕开构造器，仅装配开场路径实际使用的状态。
        var manager = mock(EventManager.class, CALLS_REAL_METHODS);
        var lobbies = new ArrayList<>(List.of(new Pair<>(false, 0L)));
        var permits = new Semaphore(1);
        set(manager, "iv", iv);
        set(manager, "name", "CQBattle");
        set(manager, "onLoadInstances", 0);
        set(manager, "instances", new HashMap<>());
        set(manager, "openedLobbys", lobbies);
        set(manager, "lobbyLock", new ReentrantLock());
        set(manager, "startLock", new ReentrantLock());
        set(manager, "playerPermit", new HashSet<>());
        set(manager, "startSemaphore", permits);
        for (int i = 0; i < 2; i++) {
            assertFalse(manager.startInstance(0, expedition));
            assertFalse(lobbies.get(0).left);
            assertEquals(1, permits.availablePermits());
        }
        verify(iv, times(2)).invokeFunction("setup", 2);
        verify(iv, never()).invokeFunction("getEventTimeout");
        verify(expedition, never()).startBattle(anyString(), any());
    }

    @Test
    void rosterRejectsThirdPartyAndForcedEntryEvenDuringRegistration() {
        var event = mock(EventInstanceManager.class, CALLS_REAL_METHODS);
        var expedition = mock(Expedition.class);
        var member = mock(Character.class);
        var stranger = mock(Character.class);
        when(member.getId()).thenReturn(42);
        when(stranger.getId()).thenReturn(99);
        when(stranger.isLoggedInWorld()).thenReturn(true);
        // 模拟名单冻结后首人掉线，实例尚未清理。强制传送和未报名者均不能补进。
        assertFalse(event.registerBattle(expedition, List.of(member)));
        assertFalse(event.admitForcedPlayer(stranger));
        event.registerPlayer(stranger);
        verify(stranger, never()).setEventInstance(any());
    }
}
