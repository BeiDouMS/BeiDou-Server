package org.gms.management;

import org.gms.dao.mapper.AccountAdminMapper;
import org.gms.dao.mapper.AccountAdminMapper.Member;
import org.gms.dao.mapper.AccountAdminMapper.State;
import org.gms.dao.mapper.ManagementAccessMapper;
import org.gms.exception.BizException;
import org.gms.management.AccountAdminService.Action;
import org.gms.management.AccountAdminService.Change;
import org.gms.management.AccountAdminService.Profile;
import org.gms.model.dto.AddAccountDTO;
import org.gms.model.dto.UpdateAccountByGmDTO;
import org.gms.portal.PortalSessions;
import org.gms.service.AccountService;
import org.gms.service.UserDetailsImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminAccountMaintenanceTest {
    private static final String BASE = "/management/v1/accounts/";
    private static final UserDetailsImpl ACTOR = new UserDetailsImpl(1, "operator", "", List.of());
    private static final AdminPermissions ROOT = new AdminPermissions(Set.of("root"), Set.of(AdminPermissions.ROOT));
    private final AccountAdminMapper mapper = mock(AccountAdminMapper.class);
    private final ManagementAccessMapper roles = mock(ManagementAccessMapper.class);
    private final AccessService access = mock(AccessService.class);
    private final AccountService accounts = mock(AccountService.class);
    private final PortalSessions portal = mock(PortalSessions.class);
    private final PlatformTransactionManager tx = mock(PlatformTransactionManager.class);
    private AccountAdminService service;

    private static State row(int login, int banned, int webadmin, int stale, int unused, String stamp) {
        return new State(21, "sample02", login, banned, webadmin, "Nick", 10, 0, 3, 3,
                "2000-05-02", "example@example.invalid", stale, unused, stamp);
    }

    @BeforeEach void setup() {
        service = spy(new AccountAdminService(mapper, roles, access, accounts, portal, tx));
        doReturn(false).when(service).active(anyInt(), anyList());
        when(access.permissions(1)).thenReturn(ROOT);
        when(tx.getTransaction(any())).thenAnswer(invocation -> new SimpleTransactionStatus());
        stub(row(0, 0, 0, 0, 1, "seed"));
    }

    private void stub(State state) {
        when(mapper.find(21)).thenReturn(state);
        when(mapper.lock(21)).thenReturn(state);
    }

    private Change change(Action action) {
        return new Change(21, "sample02", service.view(21, ACTOR).version(),
                action == Action.BAN ? "reason" : null, action == Action.REMOVE ? "sample02" : null, null);
    }

    @Test void verbsHaveSeparatePermissionsAndOldMutationsRemainOwnerOnly() {
        assertEquals("game:account:list", AdminPolicy.required("GET " + BASE + "{id}"));
        for (String key : List.of("edit", "ban", "unban", "reset", "remove")) {
            assertEquals("game:account:" + key, AdminPolicy.required("POST " + BASE + key));
        }
        for (String endpoint : List.of("PUT /account/v1/{id}", "DELETE /account/v1/{id}",
                "PUT /account/v1/{id}/ban", "PUT /account/v1/{id}/unban", "PUT /account/v1/{id}/reset/logged")) {
            assertEquals(AdminPermissions.INTERNAL, AdminPolicy.required(endpoint));
        }
    }

    @Test void rejectsMalformedOrEscalatingPayloadBeforeDatabaseUse() {
        var controller = new AccountAdminController(service);
        String prefix = "{\"requestId\":\"cfc52917-e935-4313-bdf2-e217f2a14136\",\"data\":";
        for (String data : List.of("{\"id\":21.5}", "{\"id\":\"21\"}", "{\"id\":21,\"id\":22}",
                "{\"id\":21,\"name\":12}", "{\"profile\":{\"webadmin\":1}}", "{\"profile\":{\"nxCredit\":100}}",
                "{\"actor\":1}", "{\"id\":1}}{}")) {
            byte[] body = (prefix + data + "}").getBytes(StandardCharsets.UTF_8);
            assertThrows(BizException.class, () -> controller.edit(body, ACTOR));
        }
        verify(mapper, never()).lock(anyInt());
        var invalid = new AddAccountDTO();
        invalid.setName("bad name");
        assertThrows(BizException.class, () -> service.register(invalid));
        verifyNoInteractions(accounts);
    }

    @Test void protectsActorAdminAssignmentsAndAllPrivilegedCharacters() {
        var ban = change(Action.BAN);
        assertEquals(403, assertThrows(BizException.class, () -> service.view(1, ACTOR)).getErrorCode());
        assertThrows(BizException.class, () -> service.change(Action.BAN, ban,
                new UserDetailsImpl(21, "sample02", "", List.of())));
        when(mapper.lock(21)).thenReturn(row(0, 0, 1, 0, 1, "seed"));
        assertThrows(BizException.class, () -> service.change(Action.BAN, ban, ACTOR));
        stub(row(0, 0, 0, 0, 1, "seed"));
        when(roles.lockAssignments(21)).thenReturn(List.of("support"));
        assertThrows(BizException.class, () -> service.change(Action.BAN, ban, ACTOR));
        when(roles.lockAssignments(21)).thenReturn(List.of());
        when(mapper.lockMembers(21)).thenReturn(List.of(new Member(1, 0, 0), new Member(2, 1, 4)));
        assertThrows(BizException.class, () -> service.legacy(Action.BAN, 21, "reason", null, ACTOR));
        verify(mapper, never()).ban(anyInt(), anyString());
    }

    @Test void revokesAllSessionsAfterCommitAndLeavesThemAloneOnFailure() {
        var change = change(Action.BAN);
        when(mapper.ban(21, "reason")).thenReturn(0, 1);
        assertEquals(409, assertThrows(BizException.class, () -> service.change(Action.BAN, change, ACTOR)).getErrorCode());
        verify(tx).rollback(any());
        verifyNoInteractions(portal);
        service.change(Action.BAN, change, ACTOR);
        var order = inOrder(tx, portal);
        order.verify(tx).commit(any());
        order.verify(portal).revokeAccount(21);
    }

    @Test void rejectsActiveAndRecentlySwitchedSessionsEvenForOwner() {
        for (int loggedin : List.of(0, 1, 2)) {
            stub(row(loggedin, 0, 0, 0, 0, "recent"));
            var reset = change(Action.RESET);
            assertThrows(BizException.class, () -> service.change(Action.RESET, reset, ACTOR));
            if (loggedin != 0) {
                var ban = change(Action.BAN);
                assertThrows(BizException.class, () -> service.change(Action.BAN, ban, ACTOR));
            }
        }
        stub(row(2, 0, 0, 1, 0, "stale"));
        doReturn(true).when(service).active(eq(21), anyList());
        assertFalse(service.view(21, ACTOR).canReset());
        assertThrows(BizException.class, () -> service.legacy(Action.RESET, 21, null, null, ACTOR));
        verify(mapper, never()).reset(21);
        doReturn(false).when(service).active(eq(21), anyList());
        when(mapper.reset(21)).thenReturn(1);
        service.change(Action.RESET, change(Action.RESET), ACTOR);
        verify(mapper).reset(21);
        verifyNoInteractions(portal);
        verify(mapper, never()).ban(anyInt(), anyString());
    }

    @Test void staleOrChangedTargetIsRejectedAndBanReversalIsAtomic() {
        var change = change(Action.BAN);
        when(mapper.lock(21)).thenReturn(row(0, 0, 0, 0, 1, "changed"));
        assertThrows(BizException.class, () -> service.change(Action.BAN, change, ACTOR));
        verify(mapper, never()).ban(anyInt(), anyString());
        stub(row(0, 0, 0, 0, 1, "seed"));
        when(mapper.ban(21, "reason")).thenReturn(1);
        service.change(Action.BAN, change, ACTOR);
        verify(mapper).ban(21, "reason");
        stub(row(0, 1, 0, 0, 0, "banned"));
        when(mapper.unban(21)).thenReturn(1);
        doThrow(new IllegalStateException()).when(mapper).clearIpBans(21);
        var unban = change(Action.UNBAN);
        assertThrows(BizException.class, () -> service.change(Action.UNBAN, unban, ACTOR));
        verify(mapper).clearMacBans(21);
        verify(tx, times(2)).rollback(any());
        verify(tx).commit(any());
    }

    @Test void delegatedEditorCannotTakeOverCredentialsOrPassOldOwnerWrites() {
        when(access.permissions(1)).thenReturn(new AdminPermissions(Set.of("editor"),
                Set.of("game:account:list", "game:account:edit")));
        var view = service.view(21, ACTOR);
        assertNull(view.birthday());
        assertNull(view.email());
        assertFalse(view.sensitive());
        var secret = new Profile("New", 1, 0, 3, 4, null, null, "fixture-only", null, null);
        var change = new Change(21, "sample02", view.version(), null, null, secret);
        assertThrows(BizException.class, () -> service.change(Action.EDIT, change, ACTOR));
        assertThrows(BizException.class, () -> service.change(Action.BAN, change(Action.BAN), ACTOR));
        assertThrows(BizException.class, () -> service.legacy(Action.BAN, 21, "reason", null, ACTOR));
        verifyNoInteractions(accounts);
        var profile = new Profile("New", 1, 0, 3, 4, null, null, null, null, null);
        when(mapper.edit(21, "New", 1, 0, 3, 4, null, null, null, null, null)).thenReturn(1);
        service.change(Action.EDIT, new Change(21, "sample02", view.version(), null, null, profile), ACTOR);
        verify(mapper).edit(21, "New", 1, 0, 3, 4, null, null, null, null, null);
        verifyNoInteractions(portal);
    }

    @Test void rootProfileUsesHashAndOldAccountFormCannotModifyBalances() throws Exception {
        var fields = new Profile("Target", 0, 1, 2, 6, "1999-01-01", "", "fixture-only", "0123", "654321");
        when(accounts.encryptPassword("fixture-only")).thenReturn("fixture-hash");
        when(mapper.edit(21, "Target", 0, 1, 2, 6, "1999-01-01", "", "fixture-hash", "0123", "654321")).thenReturn(1);
        service.change(Action.EDIT, new Change(21, "sample02", service.view(21, ACTOR).version(),
                null, null, fields), ACTOR);
        verify(accounts).encryptPassword("fixture-only");
        verify(portal).revokeAccount(21);
        var old = new UpdateAccountByGmDTO();
        old.setGender(0);
        old.setMute(1);
        old.setLanguage(2);
        old.setCharacterslots(3);
        old.setNxCredit(1000);
        assertThrows(BizException.class, () -> service.legacy(Action.EDIT, 21, null, old, ACTOR));
        verify(mapper).unchangedBalances(21, 1000, null, null, null, null);
        verify(tx).commit(any());
    }

    @Test void deletionRequiresExactConfirmationAndNoCharactersAssetsOrHistory() {
        var remove = change(Action.REMOVE);
        assertThrows(BizException.class, () -> service.legacy(Action.REMOVE, 21, null, null, ACTOR));
        assertThrows(BizException.class, () -> service.change(Action.REMOVE,
                new Change(21, "sample02", remove.version(), null, "SAMPLE02", null), ACTOR));
        when(mapper.referenced(21, "sample02")).thenReturn(true);
        assertThrows(BizException.class, () -> service.change(Action.REMOVE, remove, ACTOR));
        when(mapper.referenced(21, "sample02")).thenReturn(false);
        when(mapper.members(21)).thenReturn(List.of(new Member(8, 0, 0)));
        when(mapper.lockMembers(21)).thenReturn(List.of(new Member(8, 0, 0)));
        var withCharacter = change(Action.REMOVE);
        assertThrows(BizException.class, () -> service.change(Action.REMOVE, withCharacter, ACTOR));
        verify(mapper, never()).removeUnused(anyInt());
        when(mapper.members(21)).thenReturn(List.of());
        when(mapper.lockMembers(21)).thenReturn(List.of());
        when(mapper.removeUnused(21)).thenReturn(1);
        service.change(Action.REMOVE, remove, ACTOR);
        verify(mapper).removeUnused(21);
        verify(portal).revokeAccount(21);
    }
}
