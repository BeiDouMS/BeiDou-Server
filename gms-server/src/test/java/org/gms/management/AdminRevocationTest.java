package org.gms.management;

import org.gms.dao.mapper.ManagementAccessMapper;
import org.gms.service.UserDetailsImpl;
import org.junit.jupiter.api.*;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Set;

import static org.mockito.Mockito.*;

class AdminRevocationTest {
    private final ManagementAccessMapper mapper = mock(ManagementAccessMapper.class);
    private final AdminSessions sessions = mock(AdminSessions.class);
    private final AccessService service = new AccessService(mapper, sessions);
    private final UserDetailsImpl actor = new UserDetailsImpl(1, "owner", "", List.of());

    @BeforeEach void begin() { TransactionSynchronizationManager.initSynchronization(); }
    @AfterEach void end() { TransactionSynchronizationManager.clearSynchronization(); }

    @Test void changingARoleRevokesEveryHolderOnlyAfterCommit() {
        when(mapper.editRole("support", "Support", 2)).thenReturn(1);
        when(mapper.assignedUsers("support")).thenReturn(List.of(7, 9));
        service.save(new AccessService.RoleForm("support", "Support", 2, Set.of("game:account:list")), actor);
        verifyNoInteractions(sessions);
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        verify(sessions).revokeUser(7);
        verify(sessions).revokeUser(9);
        verifyNoMoreInteractions(sessions);
    }

    @Test void revokeOneAccountAfterAssignmentCommit() {
        when(mapper.lockTarget("operator")).thenReturn(9);
        when(mapper.lockAssignments(9)).thenReturn(List.of("cashier"));
        service.assign(new AccessService.Assignment("operator", Set.of(), Set.of("cashier")), actor);
        verify(mapper).enable(9, 0);
        verifyNoInteractions(sessions);
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        verify(sessions).revokeUser(9);
        verifyNoMoreInteractions(sessions);
    }

    @Test void rollbackDoesNotClearActiveLogins() {
        when(mapper.lockTarget("operator")).thenReturn(9);
        when(mapper.lockRole("reviewer")).thenReturn("reviewer");
        service.assign(new AccessService.Assignment("operator", Set.of("reviewer"), Set.of()), actor);
        TransactionSynchronizationManager.getSynchronizations().forEach(
                hook -> hook.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
        verifyNoInteractions(sessions);
    }
}
