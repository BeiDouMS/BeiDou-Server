package org.gms.management;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class BossDropPermissionsTest {
    private static final String LIST = "game:expeditionboss:list";
    private static final String EDIT = "game:expeditionboss:edit";
    private static final String REMOVE = "game:expeditionboss:remove";

    @Test void dropRulesReuseTheExpeditionMenuAndRequireDistinctGrants() {
        var reader = new AdminPermissions(Set.of("read"), Set.of(LIST));
        var editor = new AdminPermissions(Set.of("staff"), Set.of(LIST, EDIT));
        var resetter = new AdminPermissions(Set.of("staff"), Set.of(LIST, REMOVE));
        assertTrue(reader.menus().contains("/game/expeditionBoss"));
        assertEquals(LIST, OperationRegistry.required("GET /expeditionBoss/v1/getDropRules", reader));
        String save = OperationRegistry.required("POST /expeditionBoss/v1/setDropRule", reader);
        String reset = OperationRegistry.required("POST /expeditionBoss/v1/resetDropRule", reader);
        assertEquals(EDIT, save);
        assertEquals(REMOVE, reset);
        assertFalse(reader.can(save));
        assertFalse(reader.can(reset));
        assertTrue(editor.can(save));
        assertFalse(editor.can(reset));
        assertFalse(resetter.can(save));
        assertTrue(resetter.can(reset));
    }
}
