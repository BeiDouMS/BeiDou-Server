package org.gms.service;

import org.gms.model.dto.WildBossBatchReqDTO;
import org.gms.server.wildboss.WildBossManager;
import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class ManagedSpawnTest {
    @Test void emptySelectionNeverExpandsAndConfirmedTargetsAreRechecked() {
        var manager = mock(WildBossManager.class);
        var service = new WildBossService(manager);
        var input = new WildBossBatchReqDTO();
        assertEquals(0, service.batchSpawn(input, "ops"));
        input.setChannels(List.of(1));
        input.setDefKeys(List.of("test"));
        input.setTargets(List.of());
        assertEquals(0, service.batchSpawn(input, "ops"));
        verifyNoInteractions(manager);
        var target = new WildBossBatchReqDTO.Target();
        target.setDefKey("test");
        target.setChannelId(1);
        input.setTargets(List.of(target, target));
        input.setDeadOnly(true);
        var state = mock(WildBossManager.BossState.class);
        when(manager.getState(0, 1, "test")).thenReturn(state);
        when(state.getStatus()).thenReturn(WildBossManager.Status.ALIVE);
        assertEquals(0, service.batchSpawn(input, "ops"));
        verify(manager, never()).spawnNow(anyInt(), anyInt(), anyString(), anyString());
        when(state.getStatus()).thenReturn(WildBossManager.Status.DEAD);
        when(manager.spawnIfDead(0, 1, "test", "ops")).thenReturn(true);
        assertEquals(1, service.batchSpawn(input, "ops"));
        verify(manager).spawnIfDead(0, 1, "test", "ops");
        verify(manager, never()).spawnNow(anyInt(), anyInt(), anyString(), anyString());
    }
}
