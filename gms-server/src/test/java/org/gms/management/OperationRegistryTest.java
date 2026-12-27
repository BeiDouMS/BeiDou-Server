package org.gms.management;

import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.TreeSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class OperationRegistryTest {
    @Test void completeRolesAreNotTruncatedByDatabaseConcatenation() {
        var rows = AdminPermissions.ASSIGNABLE.stream().sorted()
                .map(k -> Map.<String, Object>of("roleKey", "ops", "grantKey", k)).toList();
        var role = AccessService.roleDirectory(rows).getFirst();
        String actual = (String) role.get("grantsCsv");
        assertTrue(actual.length() > 1024);
        assertEquals(AdminPermissions.ASSIGNABLE, Set.of(actual.split(",")));
        assertFalse(role.containsKey("grantKey"));
        assertEquals("", AccessService.roleDirectory(List.of(Map.of("roleKey", "empty"))).getFirst().get("grantsCsv"));
    }

    @Test void rootMenusContainEveryDeclaredPageExactlyOnce() throws IOException {
        var expected = new TreeSet<>(List.of(
                "/dashboard/workplace", "/account/list", "/account/player", "/game/commandInfo",
                "/game/partyQuest", "/management/content", "/management/products", "/management/orders",
                "/system/access", "/system/audit", "/game/inventory", "/game/giftBag", "/game/cdk"));
        var input = OperationRegistryTest.class.getResourceAsStream("/management/operations.tsv");
        assertNotNull(input);
        try (var rows = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            for (String line; (line = rows.readLine()) != null; ) {
                var fields = line.split("\t", -1);
                assertEquals(5, fields.length, line);
                assertTrue(fields[4].startsWith("/"), line);
                expected.add(fields[4]);
            }
        }
        assertTrue(expected.contains("/game/expeditionBoss"));
        var root = new AdminPermissions(Set.of("root"), Set.of(AdminPermissions.ROOT));
        assertEquals(List.copyOf(expected), root.menus());
    }

    @Test void allNewPermissionsRequireTheirListAndNeverImplyAnotherAction() {
        for (var key : OperationRegistry.grants(Set.of())) {
            if (key.endsWith(":list")) continue;
            var list = key.substring(0, key.lastIndexOf(':')) + ":list";
            assertFalse(AdminPermissions.valid(Set.of(key)), key);
            assertTrue(AdminPermissions.valid(Set.of(key, list)), key);
            assertFalse(new AdminPermissions(Set.of("reader"), Set.of(list)).can(key), key);
        }
    }

    @Test void sharedReadsRespectIndependentGrants() {
        var role = new AdminPermissions(Set.of("editor"), Set.of("game:lowcodescript:list"));
        assertEquals("game:lowcodescript:list", OperationRegistry.required("POST /file/v1/tree", role));
        assertFalse(role.can(AdminPolicy.required("POST /file/v1/tree/write")));
        assertFalse(role.can(AdminPolicy.required("POST /script/v1/deploy")));
        assertEquals(AdminPermissions.INTERNAL, AdminPolicy.required("PUT /script/v1/deploy"));
        assertEquals("game:weather:publish", AdminPolicy.required("POST /weather/v1/apply"));
        assertEquals("game:drop:remove", AdminPolicy.required("DELETE /drop/v1/deleteDropData/{id}"));
    }
}
