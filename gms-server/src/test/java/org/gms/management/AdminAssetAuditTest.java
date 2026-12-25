package org.gms.management;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.gms.dao.mapper.ManagementAccessMapper;
import org.gms.dao.mapper.ManagementAccessMapper.Attempt;
import org.gms.model.dto.ResultBody;
import org.gms.service.UserDetailsImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminAssetAuditTest {
    private final AccessService access = mock(AccessService.class);
    private final ManagementAccessMapper mapper = mock(ManagementAccessMapper.class);
    private final AdminPolicy policy = new AdminPolicy(access, mapper);
    private final HttpServletRequest request = mock(HttpServletRequest.class);
    private final HttpServletResponse response = mock(HttpServletResponse.class);
    private final HandlerMethod handler = mock(HandlerMethod.class);

    @AfterEach void clear() {
        RequestContextHolder.resetRequestAttributes();
        SecurityContextHolder.clearContext();
    }

    private void login(String path, String... grants) {
        var attrs = new HashMap<String,Object>();
        attrs.put(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, path);
        when(request.getAttribute(anyString())).thenAnswer(i -> attrs.get(i.getArgument(0)));
        doAnswer(i -> { attrs.put(i.getArgument(0), i.getArgument(1)); return null; })
                .when(request).setAttribute(anyString(), any());
        when(request.getMethod()).thenReturn("POST");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                new UserDetailsImpl(3, "staff", "x", List.of()), "", List.of()));
        when(access.permissions(3)).thenReturn(new AdminPermissions(Set.of("operator"), Set.of(grants)));
    }

    @Test void requiresListsAndPlaintextPermissionEvenForInconsistentDatabaseGrants() {
        var roles = new AdminPermissions(Set.of("operator"), Set.of("game:cdk:list", "game:cdk:export"));
        assertFalse(AdminPermissions.valid(roles.permissions()));
        assertFalse(roles.can("game:cdk:export"));
        assertTrue(AdminPermissions.valid(Set.of("game:cdk:list","game:cdk:codes","game:cdk:export")));
        assertFalse(AdminPermissions.valid(Set.of("game:equipment:edit")));
        assertTrue(AdminPermissions.valid(Set.of("game:inventory:list", "game:equipment:edit")));
        assertTrue(roles.menus().contains("/game/cdk"));
        assertFalse(roles.menus().contains("/game/inventory"));
        for (String op : List.of("POST /inventory/v1/updateInventory","POST /cdk/v1/createBatch",
                "GET /cdk/v1/listCodes","POST /giftbag/v1/save","GET /management/v1/cdk/export")) {
            assertEquals(AdminPermissions.INTERNAL, AdminPolicy.required(op));
        }
        assertEquals("game:inventory:list", AdminPolicy.required("GET /management/v1/inventory/characters"));
        assertEquals("game:inventory:list", AdminPolicy.required("GET /management/v1/inventory/items"));
        assertEquals("game:inventory:edit", AdminPolicy.required("POST /management/v1/inventory/edit"));
        assertEquals("game:inventory:remove", AdminPolicy.required("POST /management/v1/inventory/remove"));
        assertEquals("game:equipment:edit", AdminPolicy.required("POST /management/v1/inventory/equipment"));
        assertEquals("game:gift:list", AdminPolicy.required("GET /management/v1/giftbags/list"));
        assertEquals("game:gift:add", AdminPolicy.required("POST /management/v1/giftbags/create"));
        assertEquals("game:gift:edit", AdminPolicy.required("POST /management/v1/giftbags/edit"));
        assertEquals("game:gift:toggle", AdminPolicy.required("POST /management/v1/giftbags/toggle"));
        assertEquals("game:gift:remove", AdminPolicy.required("POST /management/v1/giftbags/remove"));
        assertEquals("game:cdk:list", AdminPolicy.required("POST /management/v1/cdk/list"));
        assertEquals("game:cdk:add", AdminPolicy.required("POST /management/v1/cdk/bags"));
        assertEquals("game:cdk:add", AdminPolicy.required("POST /management/v1/cdk/create"));
        assertEquals("game:cdk:remove", AdminPolicy.required("POST /management/v1/cdk/remove"));
        assertEquals("game:cdk:codes", AdminPolicy.required("POST /management/v1/cdk/codes"));
        assertEquals("game:cdk:export", AdminPolicy.required("POST /management/v1/cdk/export"));
    }

    @Test void permissionDenialIsRecordedAndDoesNotEnterController() {
        login("/management/v1/cdk/codes", "game:cdk:list");
        assertFalse(policy.preHandle(request, response, handler));
        verify(response).setStatus(403);
        verify(mapper).record("staff", "game:cdk:codes", "POST /management/v1/cdk/codes", 403);
        verifyNoMoreInteractions(mapper);
    }

    @Test void stopsWhenAuditIsUnavailable() {
        login("/management/v1/inventory/edit", "game:inventory:list", "game:inventory:edit");
        assertThrows(IllegalStateException.class, () -> policy.preHandle(request, response, handler));
    }

    @Test void filtersOutNonNumericAndUnapprovedTargetsAndUsesBusinessFailureCode() {
        login("/management/v1/cdk/remove", "game:cdk:list", "game:cdk:remove");
        when(mapper.beginAttempt(any())).thenAnswer(i -> {
            Attempt row = i.getArgument(0);
            assertEquals("staff", row.getActor());
            row.setId(88);
            return 1;
        });
        assertTrue(policy.preHandle(request, response, handler));
        AdminAssetAudit.target("batch", 77);
        AdminAssetAudit.target("code", "12345678901234567890");
        AdminAssetAudit.target("item", "not-an-id");
        var body = ResultBody.success(false);
        body.setCode(40002);
        policy.beforeBodyWrite(body, null, null, null, new ServletServerHttpRequest(request), null);
        when(mapper.finishAttempt(anyLong(), anyString(), anyInt())).thenReturn(1);
        policy.afterCompletion(request, response, handler, null);
        verify(mapper).finishAttempt(88, "POST /management/v1/cdk/remove batch=77", 40002);
    }
}
