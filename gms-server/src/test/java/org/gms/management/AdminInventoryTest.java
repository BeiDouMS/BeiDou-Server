package org.gms.management;

import jakarta.servlet.http.HttpServletRequest;
import org.gms.dao.mapper.InventoryAdminMapper;
import org.gms.dao.mapper.ManagementAccessMapper;
import org.gms.exception.BizException;
import org.gms.management.InventoryAdminService.Change;
import org.gms.management.InventoryAdminService.Operation;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminInventoryTest {
    private static final String BASE = "/management/v1/inventory/";
    private static final String REV = "a".repeat(64);

    @Test void onlyTheAssignedActionAndItsReadPermissionAreAvailable() {
        var editor = new AdminPermissions(Set.of("editor"), Set.of("game:inventory:list", "game:inventory:edit"));
        for (String endpoint : new String[]{"characters", "items"}) {
            assertEquals("game:inventory:list", AdminPolicy.required("GET " + BASE + endpoint));
            assertTrue(AdminAssetAudit.applies(BASE + endpoint));
        }
        assertEquals("game:inventory:edit", AdminPolicy.required("POST " + BASE + "edit"));
        assertEquals("game:equipment:edit", AdminPolicy.required("POST " + BASE + "equipment"));
        assertEquals("game:inventory:remove", AdminPolicy.required("POST " + BASE + "remove"));
        assertTrue(editor.can(AdminPolicy.required("POST " + BASE + "edit")));
        assertFalse(editor.can(AdminPolicy.required("POST " + BASE + "equipment")));
        assertFalse(editor.can(AdminPolicy.required("POST " + BASE + "remove")));
        assertFalse(editor.can(AdminPolicy.required("POST /inventory/v1/updateInventory")));
        assertFalse(editor.can(AdminPolicy.required("POST /inventory/v1/deleteInventory")));
    }

    @Test void strictBodiesRejectUntrustedActorFractionalAmountsAndDuplicateKeys() {
        var service = mock(InventoryAdminService.class);
        var controller = new InventoryAdminController(service);
        for (String extra : new String[]{"\"actor\":1", "\"quantity\":1.5", "\"quantity\":3,\"quantity\":4",
                "\"inventoryType\":1", "\"operation\":\"REMOVE\"", "\"itemId\":1000000"}) {
            assertThrows(BizException.class, () -> controller.edit(body(extra)));
        }
        verifyNoInteractions(service);
    }

    @Test void rejectedWriteStillAttachesOnlyNumericTargetsToAudit() {
        var request = mock(HttpServletRequest.class);
        var attrs = new HashMap<String, Object>();
        doAnswer(i -> attrs.put(i.getArgument(0), i.getArgument(1))).when(request).setAttribute(anyString(), any());
        when(request.getAttribute(anyString())).thenAnswer(i -> attrs.get((String) i.getArgument(0)));
        var audit = mock(ManagementAccessMapper.class);
        when(audit.beginAttempt(any())).thenAnswer(i -> {
            ((ManagementAccessMapper.Attempt) i.getArgument(0)).setId(99L);
            return 1;
        });
        when(audit.finishAttempt(anyLong(), anyString(), anyInt())).thenReturn(1);
        var service = mock(InventoryAdminService.class);
        var change = new Change(10, "101", REV, 8, -1L, null);
        doThrow(BizException.illegalArgument()).when(service).change(Operation.EDIT, change);
        var previous = RequestContextHolder.getRequestAttributes();
        try {
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
            AdminAssetAudit.begin(audit, request, "operator", "game:inventory:edit", "POST " + BASE + "edit");
            assertThrows(BizException.class, () -> new InventoryAdminController(service).edit(body("\"quantity\":8")));
            verify(service).change(Operation.EDIT, change);
            assertTrue(AdminAssetAudit.finish(audit, request, 40002));
            verify(audit).finishAttempt(99L, "POST " + BASE + "edit character=10 item=101", 40002);
        } finally {
            RequestContextHolder.setRequestAttributes(previous);
        }
    }

    @Test void invalidPageTabAndInstanceNeverTouchTheDatabase() {
        var mapper = mock(InventoryAdminMapper.class);
        var service = new InventoryAdminService(mapper, mock(InventoryAdminRuntime.class),
                mock(PlatformTransactionManager.class));
        assertThrows(BizException.class, () -> service.characters(null, "", 1, 101));
        assertThrows(BizException.class, () -> service.characters(null, "", Integer.MAX_VALUE, 100));
        assertThrows(BizException.class, () -> service.items(10, 0));
        assertThrows(BizException.class, () -> service.items(10, 6));
        assertThrows(BizException.class, () -> service.change(Operation.REMOVE,
                new Change(10, "1 OR 1=1", REV, null, null, null)));
        verifyNoInteractions(mapper);
    }

    private static byte[] body(String field) {
        return ("""
                {"requestId":"r","data":{"characterId":10,"id":"101","revision":"%s","expiration":-1,%s}}
                """.formatted(REV, field)).getBytes(StandardCharsets.UTF_8);
    }
}
