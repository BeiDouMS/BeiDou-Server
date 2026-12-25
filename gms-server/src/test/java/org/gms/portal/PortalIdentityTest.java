package org.gms.portal;

import org.gms.dao.entity.AccountsDO;
import org.gms.dao.mapper.PortalPlayerMapper;
import org.gms.exception.BizException;
import org.gms.service.AccountService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PortalIdentityTest {
    private final PortalPlayerMapper players = mock(PortalPlayerMapper.class);
    private final AccountService accounts = mock(AccountService.class);
    private final Clock clock = mock(Clock.class);
    private final PortalLimits limits = new PortalLimits();
    private final PortalSessions sessions = new PortalSessions(players, accounts, limits, clock);
    private final PortalOwnership owner = new PortalOwnership(players);
    private final AccountsDO account = AccountsDO.builder().id(41).name("player").banned(false)
            .password("stored-example").webadmin(0).build();

    @BeforeEach
    void setUp() {
        when(clock.millis()).thenReturn(100000L);
        when(players.credentialsByName("player")).thenReturn(account);
        when(players.credentialsById(41)).thenReturn(account);
        when(accounts.checkPassword("example", account)).thenReturn(true);
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void tokensAreIndependentAndExpireAtTheDeadline() {
        var first = sessions.login("player", "example", "test");
        var second = sessions.login("player", "example", "test");
        assertNotEquals(first.token(), second.token());
        assertFalse(first.toString().contains(first.token()));
        assertNull(sessions.resolve("admin-session"));
        assertEquals(41, sessions.resolve(first.token()));
        sessions.revoke(first.token());
        assertNull(sessions.resolve(first.token()));
        assertEquals(41, sessions.resolve(second.token()));
        when(clock.millis()).thenReturn(second.expiresAt());
        assertNull(sessions.resolve(second.token()));
    }

    @Test
    void changesToAccountStateInvalidateAnExistingSession() {
        var first = sessions.login("player", "example", "test");
        account.setBanned(true);
        assertNull(sessions.resolve(first.token()));
        account.setBanned(false);
        assertNull(sessions.resolve(first.token()));
        var second = sessions.login("player", "example", "test");
        account.setTempban(new Timestamp(101000));
        assertNull(sessions.resolve(second.token()));
        account.setTempban(null);
        var third = sessions.login("player", "example", "test");
        account.setPassword("changed");
        assertNull(sessions.resolve(third.token()));
    }

    @Test
    void revocationSurvivesAnUnobservedBanAndCoversConcurrentAuthentication() {
        var first = sessions.login("player", "example", "test");
        var second = sessions.login("player", "example", "test");
        sessions.revokeAccount(42);
        assertEquals(41, sessions.resolve(second.token()));
        account.setBanned(true);
        sessions.revokeAccount(41);
        account.setBanned(false);
        assertNull(sessions.resolve(first.token()));
        assertNull(sessions.resolve(second.token()));
        when(accounts.checkPassword("example", account)).thenAnswer(call -> {
            sessions.revokeAccount(41);
            return true;
        }).thenReturn(true);
        assertEquals(401, assertThrows(BizException.class,
                () -> sessions.login("player", "example", "test")).getErrorCode());
        assertEquals(41, sessions.resolve(sessions.login("player", "example", "test").token()));
    }

    @Test
    void loginFailuresDoNotDiscloseTheAccountAndAttemptsAreBounded() {
        BizException missing = assertThrows(BizException.class, () -> sessions.login("nobody", "bad", "test"));
        for (int n = 0; n < 8; n++) {
            BizException bad = assertThrows(BizException.class, () -> sessions.login("player", "bad", "test"));
            assertEquals(missing.getErrorMsg(), bad.getErrorMsg());
        }
        assertEquals(429, assertThrows(BizException.class, () -> sessions.login("player", "bad", "test")).getErrorCode());
    }

    @Test
    void otherIdentityDomainsCannotQueryCharacters() {
        var service = new PortalPlayerService(players, owner, limits);
        authenticate("41", "ROLE_ADMIN");
        assertEquals(401, assertThrows(BizException.class, owner::accountId).getErrorCode());
        assertEquals(401, assertThrows(BizException.class, () -> service.progress(27)).getErrorCode());
        verify(players, never()).progress(anyInt(), anyInt());
        authenticate("41", "ROLE_PORTAL");
        when(players.owns(41, 27)).thenReturn(true);
        assertEquals(41, owner.requireCharacter(27));
        assertEquals(404, assertThrows(BizException.class, () -> owner.requireCharacter(28)).getErrorCode());
        assertEquals(404, assertThrows(BizException.class, () -> service.character(28)).getErrorCode());
        verify(players).characters(41, 28);
        var progress = new PortalPlayerMapper.Progress(3, 2, 1, 0);
        when(players.progress(41, 27)).thenReturn(progress);
        assertEquals(progress, service.progress(27));
        assertEquals(404, assertThrows(BizException.class, () -> service.progress(28)).getErrorCode());
        verify(players).progress(41, 28);
    }

    @Test
    void playerRoutesKeepCharacterDetailsAndProgressWithoutInventoryOrEquipment() {
        var routes = new RequestMappingHandlerMapping() {
            boolean exposes(String path) {
                var matcher = new AntPathMatcher();
                for (var method : PortalPlayerController.class.getDeclaredMethods()) {
                    var mapping = getMappingForMethod(method, PortalPlayerController.class);
                    if (mapping != null && mapping.getPatternValues().stream().anyMatch(p -> matcher.match(p, path))) {
                        return true;
                    }
                }
                return false;
            }
        };
        String character = "/portal/v1/characters/27";
        assertTrue(routes.exposes(character));
        assertTrue(routes.exposes(character + "/progress"));
        assertFalse(routes.exposes(character + "/inventory"));
        assertFalse(routes.exposes(character + "/equipment"));
    }

    private void authenticate(String principal, String authority) {
        var role = new SimpleGrantedAuthority(authority);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, List.of(role)));
    }
}
