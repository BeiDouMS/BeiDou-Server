package org.gms.management;

import org.gms.service.UserDetailsImpl;
import org.gms.service.UserDetailsServiceImpl;
import org.gms.util.JwtUtils;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminPolicyTest {
    @Test void playerListPermissionCannotIssueResourcesOrReadAccountDetails() {
        var reader = AdminPermissions.from(List.of(Map.of("roleKey", "observer", "permissionKey", "game:player:list")));
        assertTrue(AdminPermissions.valid(reader.permissions()));
        assertEquals(List.of("/account/player", "/dashboard/workplace"), reader.menus());
        assertTrue(reader.can(AdminPolicy.required("POST /character/v1/online/list")));
        assertFalse(reader.can(AdminPolicy.required("POST /give/v1/resource")));
        assertFalse(reader.can(AdminPolicy.required("GET /character/v1/account/{accountId}")));
        assertFalse(reader.can(AdminPolicy.required("POST /common/v1/getEquipmentInfoByItemId")));
        assertTrue(AdminPermissions.from(List.of(Map.of("roleKey", "root")))
                .can(AdminPolicy.required("POST /give/v1/resource")));
    }

    @Test void cashierCannotApproveIssueOrOpenLegacyTools() {
        AdminPermissions p = AdminPermissions.from(List.of(
                Map.of("roleKey", "cashier", "permissionKey", "game:order:list"),
                Map.of("roleKey", "cashier", "permissionKey", "game:order:receive")));
        String endpoint = "POST /management/v1/commerce/orders/{orderNo}/";
        assertTrue(p.can(AdminPolicy.required(endpoint + "receive")));
        assertFalse(p.can(AdminPolicy.required(endpoint + "review")));
        assertFalse(p.can(AdminPolicy.required(endpoint + "deliver")));
        assertFalse(p.can(AdminPolicy.required("GET /management/v1/access/directory")));
        assertFalse(p.can(AdminPolicy.required("GET /server/v1/shutdown")));
        assertEquals(List.of("/dashboard/workplace", "/management/orders"), p.menus());
    }

    @Test void onlyBootstrapOwnerGetsWildcardAndUnassignedUsersHaveNoRoutes() {
        var p = AdminPermissions.from(List.of(Map.of("roleKey", "support", "permissionKey", "*:*:*")));
        assertFalse(p.can(AdminPermissions.INTERNAL));
        assertFalse(AdminPermissions.valid(Set.of("game:order:review")));
        assertTrue(AdminPermissions.valid(Set.of("game:order:review", "game:order:list")));
        assertFalse(AdminPermissions.valid(Set.of("*:*:*")));
        assertTrue(AdminPermissions.from(List.of()).menus().isEmpty());
        assertTrue(AdminPermissions.from(List.of(Map.of("roleKey", "root"))).can(AdminPermissions.INTERNAL));
    }

    @Test void sessionRequiresOriginalIdentityAndEndsOnPasswordChangeOrLogout() {
        var jwt = mock(JwtUtils.class);
        var users = mock(UserDetailsServiceImpl.class);
        when(jwt.generateJwtToken("operator")).thenReturn("fake-a", "fake-b");
        when(jwt.validateJwtToken(anyString())).thenReturn(true);
        var sessions = new AdminSessions(jwt, users, 30000);
        var authorities = List.of(new SimpleGrantedAuthority("ROLE_ADMIN"));
        var operator = new UserDetailsImpl(7, "operator", "p1", authorities);
        when(users.loadUserByUsername("operator")).thenReturn(operator);
        assertNull(sessions.resolve("swagger"));
        assertNull(sessions.resolve("plr_example"));
        String token = sessions.issue(7, "operator", "p1");
        assertEquals(operator, sessions.resolve(token));
        assertEquals(token, sessions.refresh(token, operator));
        sessions.revoke(token);
        assertNull(sessions.resolve(token));
        token = sessions.issue(7, "operator", "p1");
        when(users.loadUserByUsername("operator")).thenReturn(new UserDetailsImpl(7, "operator", "p2", authorities));
        assertNull(sessions.resolve(token));
        assertNull(sessions.refresh(token, operator));
    }
}
