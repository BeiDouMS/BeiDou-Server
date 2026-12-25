package org.gms.management;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.gms.dao.mapper.ManagementAccessMapper;
import org.gms.exception.BizException;
import org.gms.server.artisan.ArtisanAdminService;
import org.gms.service.UserDetailsImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArtisanAdminControllerTest {
    private static final String PATH = "/management/v1/artisan/";
    private static final String QUEST = "game:quest:list";
    private static final String VIEW = "game:artisan:list";
    private static final String RETRY = "game:artisan:retry";
    private static final String ID = "0123456789abcdef0123456789abcdef";
    private final UserDetailsImpl staff = new UserDetailsImpl(12, "staff", "", List.of());
    private final ArtisanAdminService service = mock(ArtisanAdminService.class);
    private final ArtisanAdminController api = new ArtisanAdminController(service);

    @AfterEach void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test void queryAndRetryAreSeparateGrantsWithinTheQuestMenu() {
        for (String op : List.of("rules", "snapshot", "audit", "simulate")) {
            assertEquals(VIEW, AdminPolicy.required("GET " + PATH + op));
            assertTrue(AdminAssetAudit.applies(PATH + op));
        }
        assertEquals(RETRY, AdminPolicy.required("POST " + PATH + "retry"));
        assertEquals(AdminPermissions.INTERNAL, AdminPolicy.required("GET " + PATH + "retry"));
        assertFalse(AdminPermissions.valid(Set.of(VIEW)));
        assertFalse(AdminPermissions.valid(Set.of(QUEST, RETRY)));
        assertFalse(new AdminPermissions(Set.of("staff"), Set.of(VIEW, RETRY)).can(RETRY));
        var reader = new AdminPermissions(Set.of("staff"), Set.of(QUEST, VIEW, "game:quest:edit"));
        assertTrue(reader.menus().contains("/game/partyQuest"));
        assertTrue(reader.can(VIEW));
        assertFalse(reader.can(RETRY));
        assertTrue(AdminPermissions.valid(Set.of(QUEST, VIEW, RETRY)));
        assertTrue(new AdminPermissions(Set.of("staff"), Set.of(QUEST, VIEW, RETRY)).can(RETRY));
    }

    @Test void rejectsForeignSessionsReadOnlyStaffAndMissingAuditJournal() {
        var request = mock(HttpServletRequest.class);
        var response = mock(HttpServletResponse.class);
        var handler = mock(HandlerMethod.class);
        var access = mock(AccessService.class);
        var journal = mock(ManagementAccessMapper.class);
        var policy = new AdminPolicy(access, journal);
        when(request.getMethod()).thenReturn("POST");
        when(request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE)).thenReturn(PATH + "retry");
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("player", "", List.of()));
        assertFalse(policy.preHandle(request, response, handler));
        verify(response).setStatus(403);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(staff, "", List.of()));
        when(access.permissions(12)).thenReturn(new AdminPermissions(Set.of("staff"), Set.of(QUEST, VIEW)));
        assertFalse(policy.preHandle(request, response, handler));
        verify(journal).record("staff", RETRY, "POST " + PATH + "retry", 403);
        when(access.permissions(12)).thenReturn(new AdminPermissions(Set.of("staff"), Set.of(QUEST, VIEW, RETRY)));
        assertThrows(IllegalStateException.class, () -> policy.preHandle(request, response, handler));
        verifyNoInteractions(service);
    }

    private static byte[] request(String reason) {
        return ("{\"requestId\":\"test\",\"data\":{\"settlementId\":\"" + ID + "\",\"reason\":\"" + reason + "\"}}")
                .getBytes(StandardCharsets.UTF_8);
    }

    @Test void retryUsesServerOperatorAndOnlyTheOriginalSettlement() {
        Map<String, Object> row = Map.of("characterId", 20, "settlementId", ID, "status", "SETTLED");
        when(service.retry(ID, 12, "核对")).thenReturn(row);
        var result = api.retry(request(" 核对 "), staff);
        assertEquals("test", result.getResponseId());
        assertSame(row, result.getData());
        verify(service).retry(ID, 12, "核对");
    }

    @Test void rejectsInvalidBodiesBeforeSettlement() {
        assertThrows(BizException.class, () -> api.retry(request("核对"), null));
        assertThrows(BizException.class, () -> api.retry(request("核对"), new UserDetailsImpl(0, "staff", "", List.of())));
        for (String reason : List.of(" ", "x".repeat(81), "x\\ny", "x\\u007fy")) {
            assertThrows(BizException.class, () -> api.retry(request(reason), staff));
        }
        String ok = new String(request("test"), StandardCharsets.UTF_8);
        for (String invalid : List.of("null", "[]", ok + "{}", ok.replace(ID, "123"), ok.replace(ID, ID.toUpperCase()),
                ok.replace("\"reason\":", "\"operatorId\":99,\"reason\":"),
                ok.replace("\"reason\":", "\"reason\":\"x\",\"reason\":"),
                ok.replace("\"reason\":\"test\"", "\"reason\":123"))) {
            assertThrows(BizException.class, () -> api.retry(invalid.getBytes(StandardCharsets.UTF_8), staff));
        }
        verifyNoInteractions(service);
    }

    @Test void boundsQueriesAndRedactsBusinessExceptions() {
        assertThrows(BizException.class, () -> api.snapshot(-1));
        assertThrows(BizException.class, () -> api.audit(1, 0));
        assertThrows(BizException.class, () -> api.audit(1, 101));
        assertThrows(BizException.class, () -> api.simulate(0, true));
        assertThrows(BizException.class, () -> api.simulate(6, true));
        verifyNoInteractions(service);
        when(service.snapshot(21)).thenThrow(new IllegalArgumentException("private snapshot"));
        when(service.retry(ID, 12, "test")).thenThrow(new IllegalStateException("private retry"));
        assertEquals(40002, assertThrows(BizException.class, () -> api.snapshot(21)).getErrorCode());
        assertEquals(50003, assertThrows(BizException.class, () -> api.retry(request("test"), staff)).getErrorCode());
    }
}
