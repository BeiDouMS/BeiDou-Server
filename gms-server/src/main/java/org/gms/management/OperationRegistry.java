package org.gms.management;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Generated contract uses the actual Spring MVC patterns, never untrusted path strings. */
final class OperationRegistry {
    private static final Map<String, List<String>> ROUTES = new HashMap<>();
    private static final Map<String, String> MENUS = new HashMap<>();
    private static final Set<String> GRANTS = new HashSet<>();

    static {
        var stream = OperationRegistry.class.getResourceAsStream("/management/operations.tsv");
        if (stream == null) throw new IllegalStateException("Missing operation contract");
        try (var rows = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = rows.readLine()) != null) {
                String[] row = line.split("\\t");
                if (row.length != 5) throw new IllegalStateException("Invalid operation contract");
                String base = "game:" + row[0] + ":";
                String key = base + row[1];
                GRANTS.add(key);
                MENUS.put(row[4], base + "list");
                ROUTES.computeIfAbsent(row[2] + " " + row[3], ignored -> new ArrayList<>()).add(key);
            }
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    // The first 13 pages predate the generated game:* permission namespace.
    // Load their existing keys without implicitly making owner-only keys assignable.
    static {
        var stream = OperationRegistry.class.getResourceAsStream("/management/native-actions.tsv");
        if (stream == null) throw new IllegalStateException("Missing native action contract");
        try (var rows = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            for (String line : rows.lines().toList()) {
                String[] row = line.split("\t");
                if (row.length != 5) throw new IllegalStateException("Invalid native action contract");
                String key = "-".equals(row[4]) ? "" : row[4];
                ROUTES.computeIfAbsent(row[2] + " " + row[3], ignored -> new ArrayList<>()).add(key);
            }
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    static Set<String> grants(Set<String> original) {
        Set<String> result = new HashSet<>(original);
        result.addAll(GRANTS);
        return Set.copyOf(result);
    }

    static Map<String, String> menus(Map<String, String> original) {
        Map<String, String> result = new HashMap<>(original);
        result.putAll(MENUS);
        return Map.copyOf(result);
    }

    static boolean contains(String operation) {
        return ROUTES.containsKey(operation);
    }

    /** Shared read/actions can have several legitimate entry pages. Require one complete grant. */
    static String required(String operation, AdminPermissions actor) {
        var choices = ROUTES.get(operation);
        if (choices == null) return AdminPermissions.INTERNAL;
        if (actor != null) {
            for (String grant : choices) if (actor.can(grant)) return grant;
        }
        return choices.getFirst();
    }

    private OperationRegistry() {}
}
