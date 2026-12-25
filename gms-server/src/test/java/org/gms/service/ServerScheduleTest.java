package org.gms.service;

import org.gms.dao.entity.AccountsDO;
import org.gms.dao.mapper.ManagementAccessMapper;
import org.gms.exception.BizException;
import org.gms.management.AccessService;
import org.gms.management.AdminPermissions;
import org.gms.net.netty.GameListenerControl.State;
import org.gms.net.netty.GameListenerControl.Status;
import org.gms.service.ServerService.Phase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 手动推进调度回调，既不操作真实端口，也不连接游戏或数据库。 */
class ServerScheduleTest {
    private final ManagementAccessMapper audit = mock(ManagementAccessMapper.class);
    private final AccessService access = mock(AccessService.class);
    private final AccountService accounts = mock(AccountService.class);
    private final UserDetailsImpl actor = new UserDetailsImpl(17, "operator", "", List.of());
    private final ScheduledFuture<?> scheduled = mock(ScheduledFuture.class);
    private final Status running = new Status(State.RUNNING, "net-1", 3, 3);
    private final Status stopped = new Status(State.STOPPED, "net-2", 0, 3);
    private final ServerService service = spy(new ServerService(accounts, access, audit));
    private Runnable callback;
    private Status actual = running;
    private String revision;

    @BeforeEach
    void setup() {
        when(accounts.findById(17)).thenReturn(AccountsDO.builder()
                .id(17).name("operator").webadmin(1).banned(false).build());
        when(access.permissions(17)).thenReturn(new AdminPermissions(Set.of("root"), Set.of(AdminPermissions.ROOT)));
        when(audit.beginAttempt(any())).thenAnswer(invocation -> {
            invocation.<ManagementAccessMapper.Attempt>getArgument(0).setId(81);
            return 1;
        });
        when(audit.finishAttempt(anyLong(), anyString(), anyInt())).thenReturn(1);
        when(scheduled.getDelay(TimeUnit.MILLISECONDS)).thenReturn(299999L);
        doAnswer(call -> {
            callback = call.getArgument(0);
            return scheduled;
        }).when(service).enqueue(any(), anyInt());
        doReturn(true).when(service).broadcast(anyString(), anyInt());
        doAnswer(call -> actual).when(service).readListeners();
        doAnswer(call -> actual = stopped).when(service).switchListeners(anyBoolean(), any());
        revision = service.listeners().revision();
    }

    @AfterEach
    void close() {
        service.closeScheduler();
    }

    @Test
    void cancellingInvalidatesThePlanEvenIfTheOldTimerHasAlreadyBeenDequeued() {
        var scheduledView = service.schedulePause(revision, 5, actor);
        assertEquals(Phase.SCHEDULED, scheduledView.countdown().state());
        assertEquals(300, scheduledView.countdown().remainingSeconds());
        assertNotEquals(revision, scheduledView.revision());
        verify(service).broadcast("scheduled", 5);
        assertThrows(BizException.class, () -> service.cancelPause(revision));
        assertThrows(BizException.class, () -> service.changeListeners(false, scheduledView.revision()));
        assertThrows(BizException.class, () -> service.schedulePause(scheduledView.revision(), 1, actor));
        var old = callback;
        var cancelled = service.cancelPause(scheduledView.revision());
        assertEquals(Phase.CANCELLED, cancelled.countdown().state());
        verify(service).broadcast("cancelled", 0);
        verify(audit).finishAttempt(eq(81L), contains("CANCELLED"), eq(20000));
        service.schedulePause(cancelled.revision(), 5, actor);
        old.run();
        verify(service, never()).switchListeners(anyBoolean(), any());
        assertEquals(Phase.SCHEDULED, service.listeners().countdown().state());
    }

    @Test
    void expiryPausesOnceAndKeepsAnIndependentAuditResult() {
        var view = service.schedulePause(revision, 5, actor);
        callback.run();
        callback.run();
        assertEquals(Phase.COMPLETED, service.listeners().countdown().state());
        assertEquals(State.STOPPED, service.listeners().state());
        verify(service).switchListeners(false, running);
        verify(service).broadcast("paused", 0);
        verify(audit).finishAttempt(eq(81L), contains("COMPLETED"), eq(20000));
        assertThrows(BizException.class, () -> service.cancelPause(view.revision()));
    }

    @Test
    void revokingTheOwnerOrChangingChannelsPreventsDelayedAction() {
        service.schedulePause(revision, 5, actor);
        actual = new Status(State.RUNNING, "net-3", 4, 4);
        callback.run();
        verify(audit).finishAttempt(eq(81L), contains("FAILED"), eq(409));
        service.schedulePause(service.listeners().revision(), 5, actor);
        when(access.permissions(17)).thenReturn(new AdminPermissions(Set.of(), Set.of()));
        callback.run();
        verify(audit).finishAttempt(eq(81L), contains("FAILED"), eq(403));
        verify(service, never()).switchListeners(anyBoolean(), any());
        assertEquals(Phase.FAILED, service.listeners().countdown().state());
    }

    @Test
    void invalidTimeFailedNoticeAndMissingAuditDoNotLeaveAnArmedTask() {
        for (int minutes : List.of(0, -1, 61)) {
            assertThrows(BizException.class, () -> service.schedulePause(revision, minutes, actor));
        }
        assertThrows(BizException.class, () -> service.schedulePause(revision, 5, null));
        verifyNoInteractions(audit);
        doReturn(false).when(service).broadcast("scheduled", 5);
        assertThrows(BizException.class, () -> service.schedulePause(revision, 5, actor));
        callback.run();
        assertEquals(Phase.FAILED, service.listeners().countdown().state());
        doReturn(0).when(audit).beginAttempt(any());
        assertThrows(BizException.class, () -> service.schedulePause(service.listeners().revision(), 5, actor));
        verify(service).enqueue(any(), eq(5));
        verify(service, never()).switchListeners(anyBoolean(), any());
    }
}
