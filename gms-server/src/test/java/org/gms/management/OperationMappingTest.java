package org.gms.management;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Controller;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

class OperationMappingTest {
    private static final class Mappings extends RequestMappingHandlerMapping {
        Set<String> registeredHandlers() throws Exception {
            var scanner = new ClassPathScanningCandidateComponentProvider(false);
            scanner.addIncludeFilter(new AnnotationTypeFilter(Controller.class));
            var handlers = new TreeSet<String>();
            for (var bean : scanner.findCandidateComponents("org.gms")) {
                Class<?> type = Class.forName(bean.getBeanClassName(), false, getClass().getClassLoader());
                for (var method : type.getDeclaredMethods()) {
                    var mapping = getMappingForMethod(method, type);
                    if (mapping == null) continue;
                    for (var path : mapping.getPatternValues()) {
                        var pattern = AdminPolicy.registeredPattern(path, Map.of("v", "v1"));
                        for (var verb : mapping.getMethodsCondition().getMethods()) {
                            handlers.add(verb + " " + pattern);
                        }
                    }
                }
            }
            return handlers;
        }
    }

    @Test void everyGrantResolvesToAnActualMvcMapping() throws Exception {
        var handlers = new Mappings().registeredHandlers();
        var missing = new TreeSet<String>();
        try (var rows = new BufferedReader(new InputStreamReader(
                getClass().getResourceAsStream("/management/operations.tsv"), StandardCharsets.UTF_8))) {
            for (var row : rows.lines().toList()) {
                String[] parts = row.split("\t");
                var operation = parts[2] + " " + parts[3];
                if (!handlers.contains(operation)) missing.add(operation);
                String key = "game:" + parts[0] + ":" + parts[1];
                var grants = new java.util.HashSet<>(Set.of("game:" + parts[0] + ":list"));
                grants.add(key);
                assertEquals(key, OperationRegistry.required(operation, new AdminPermissions(Set.of("ops"), grants)), operation);
            }
        }
        assertTrue(missing.isEmpty(), missing::toString);
    }

    @Test void nativeContractsReachRealHandlersAndProtectOwnerActions() throws Exception {
        var handlers = new Mappings().registeredHandlers();
        var missing = new TreeSet<String>();
        var owner = AdminPermissions.from(java.util.List.of(Map.of("roleKey", "root")));
        var viewer = new AdminPermissions(Set.of("ops"), Set.of("game:command:list", "game:player:list"));
        try (var rows = new BufferedReader(new InputStreamReader(
                getClass().getResourceAsStream("/management/native-actions.tsv"), StandardCharsets.UTF_8))) {
            for (String row : rows.lines().toList()) {
                String[] fields = row.split("\t");
                String op = fields[2] + " " + fields[3];
                if (!handlers.contains(op)) missing.add(op);
                assertTrue(OperationRegistry.contains(op), op);
                assertTrue(owner.can(OperationRegistry.required(op, owner)), op);
                if (!fields[1].equals("list")) assertFalse(viewer.can(OperationRegistry.required(op, viewer)), op);
                if (!op.contains("/common/")) assertEquals(fields[4].equals("-") ? "" : fields[4], AdminPolicy.required(op), op);
            }
        }
        assertTrue(missing.isEmpty(), missing::toString);
        assertFalse(AdminPermissions.ASSIGNABLE.contains("game:command:edit"));
        assertFalse(AdminPermissions.ASSIGNABLE.contains("system:listener:stop"));
        assertFalse(AdminPermissions.valid(Set.of("game:account:ban")));
        assertTrue(AdminPermissions.valid(Set.of("game:account:list", "game:account:ban")));
    }

    @Test void onlyTheKnownVersionIsNormalized() {
        var template = "/weather/{v}/region/delete/{id}";
        assertEquals("/weather/v1/region/delete/{id}", AdminPolicy.registeredPattern(template, Map.of("v", "v1", "id", "5")));
        assertEquals(template, AdminPolicy.registeredPattern(template, Map.of("v", "v2")));
        assertEquals(template, AdminPolicy.registeredPattern(template, null));
    }
}
