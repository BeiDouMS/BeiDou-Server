package org.gms.service;

import org.gms.dao.mapper.PartyQuestMapper;
import org.gms.dao.mapper.PartyQuestMapper.ChainConfig;
import org.gms.dao.mapper.PartyQuestMapper.Member;
import org.gms.dao.mapper.PartyQuestMapper.Run;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PartyQuestRunTest {
    private final PartyQuestMapper mapper = mock(PartyQuestMapper.class);
    private final PartyQuestService service = new PartyQuestService(mapper);
    private final Run run = new Run("run-1", "HenesysPQ", 0, 1);
    private final PartyQuestRun instance = new PartyQuestRun(run, () -> service);
    private final LocalDateTime now = LocalDateTime.of(2026, 12, 25, 23, 59, 59);
    private final Member a = new Member(11, "leader");
    private final Member b = new Member(12, "member");
    private final Member c = new Member(13, "late");

    @Test void onlyTheConfiguredChainsAreManaged() {
        var chains = service.getChains();
        assertEquals(14, chains.size());
        for (var chain : chains) {
            assertNotNull(PartyQuestRun.create((String) chain.get("chainKey"), 0, 1));
        }
        assertNull(PartyQuestRun.create("ZakumBattle", 0, 1));
        assertNull(PartyQuestRun.create("SHOWA", 0, 1));
        assertNull(PartyQuestRun.create(null, 0, 1));
    }

    @Test void defaultAllowsTheWholeRosterAndLateJoinsButNeverDoubleCountsReconnects() {
        when(mapper.currentTime()).thenReturn(now);
        assertNull(instance.enter(List.of(a, b, a)));
        assertNull(instance.enter(List.of(a)));
        assertNull(instance.enter(List.of(b, c)));
        for (Member member : List.of(a, a, b, c)) instance.registered(member.id());
        assertTrue(instance.complete());
        assertFalse(instance.complete());
        assertNotNull(instance.enter(List.of(new Member(14, "after"))));
        verify(mapper).recordBatch(run, List.of(a, b), "ENTER", 0, now);
        verify(mapper).recordBatch(run, List.of(c), "ENTER", 0, now);
        verify(mapper).recordBatch(eq(run), eq(List.of(a, b, c)), eq("COMPLETE"), anyLong(), eq(now));
        verify(mapper, times(2)).lockConfig(run.key());
        verify(mapper, never()).limitedMember(any(), anyList(), anyInt(), any());
    }

    @Test void disabledAndOverLimitDenyEveryoneWithoutChargingAndAllowRetryAfterReconfiguration() {
        var group = List.of(a, b);
        when(mapper.currentTime()).thenReturn(now);
        when(mapper.lockConfig(run.key())).thenReturn(new ChainConfig(run.key(), 0, false, ""),
                new ChainConfig(run.key(), 2, true, ""), new ChainConfig(run.key(), 0, true, ""));
        when(mapper.limitedMember(run, group, 2, now)).thenReturn(b.id());
        assertEquals("PartyQuest.disabled", instance.enter(group).messageKey());
        assertEquals(new PartyQuestRun.Denial("PartyQuest.limit", b.name()), instance.enter(group));
        assertFalse(instance.complete());
        verify(mapper, never()).recordBatch(any(), anyList(), anyString(), anyLong(), any());
        assertNull(instance.enter(group));
        verify(mapper).recordBatch(run, group, "ENTER", 0, now);
    }

    @Test void closingTheChainDoesNotChargeOldMembersOrIncludeRejectedLatecomers() {
        when(mapper.currentTime()).thenReturn(now);
        assertNull(instance.enter(List.of(a)));
        instance.registered(a.id());
        when(mapper.lockConfig(run.key())).thenReturn(new ChainConfig(run.key(), 3, false, ""));
        assertNull(instance.enter(List.of(a)));
        assertEquals("PartyQuest.disabled", instance.enter(List.of(a, b)).messageKey());
        assertTrue(instance.complete());
        verify(mapper).recordBatch(eq(run), eq(List.of(a)), eq("COMPLETE"), anyLong(), eq(now));
    }

    @Test void failedAdmissionNeverOpensTheInstanceOrCachesASuccess() {
        var group = List.of(a, b);
        when(mapper.currentTime()).thenReturn(now);
        when(mapper.lockConfig(run.key())).thenThrow(new IllegalStateException())
                .thenReturn(new ChainConfig(run.key(), 0, true, ""));
        assertEquals("PartyQuest.unavailable", instance.enter(group).messageKey());
        instance.registered(a.id());
        assertFalse(instance.complete());
        verify(mapper, never()).recordBatch(any(), anyList(), anyString(), anyLong(), any());
        assertNull(instance.enter(group));
        verify(mapper, times(2)).lockConfig(run.key());
        verify(mapper).recordBatch(run, group, "ENTER", 0, now);
    }

    @Test void disconnectedBeforeRegistrationAndFailedEntryDoNotCountAsCompleted() {
        when(mapper.currentTime()).thenReturn(now);
        assertNull(instance.enter(List.of(a, b)));
        instance.registered(c.id());
        assertFalse(instance.hasRegistrations());
        assertFalse(instance.complete());
        instance.registered(b.id());
        assertTrue(instance.hasRegistrations());
        assertTrue(instance.complete());
        verify(mapper).recordBatch(run, List.of(a, b), "ENTER", 0, now);
        verify(mapper).recordBatch(eq(run), eq(List.of(b)), eq("COMPLETE"), anyLong(), eq(now));
    }

    @Test void duplicateConcurrentCallbacksSettleOnce() throws Exception {
        when(mapper.currentTime()).thenReturn(now);
        var group = List.of(a, b);
        try (var pool = Executors.newFixedThreadPool(4)) {
            var tasks = IntStream.range(0, 16).mapToObj(i -> pool.submit(() -> {
                assertNull(instance.enter(group));
                instance.registered(a.id());
                instance.registered(b.id());
                return instance.complete();
            })).toList();
            int winners = 0;
            for (var task : tasks) if (task.get(5, TimeUnit.SECONDS)) winners++;
            assertEquals(1, winners);
        }
        verify(mapper).recordBatch(run, group, "ENTER", 0, now);
        verify(mapper).recordBatch(eq(run), eq(group), eq("COMPLETE"), anyLong(), eq(now));
    }
}
