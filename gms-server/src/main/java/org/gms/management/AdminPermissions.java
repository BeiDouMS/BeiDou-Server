package org.gms.management;

import java.util.*;

/** The identifiers here are contracts shared by the v1 endpoints, buttons and menu registry. */
public record AdminPermissions(Set<String> roles, Set<String> permissions) {
    public static final String ROOT = "*:*:*";
    public static final String INTERNAL = "system:owner:only";
    public static final Set<String> ASSIGNABLE = Set.of(
        "game:account:list", "game:account:add", "game:character:query", "game:player:list",
        "game:command:list", "game:quest:list", "game:quest:edit",
        "game:content:list", "game:content:edit", "game:content:publish",
        "game:product:list", "game:product:edit", "game:order:list",
        "game:order:receive", "game:order:review", "game:order:deliver",
        "game:order:reconcile", "system:audit:list"
    );
    private static final Map<String, String> MENUS = Map.of(
        "/dashboard/workplace", "", "/account/list", "game:account:list",
        "/account/player", "game:player:list",
        "/game/commandInfo", "game:command:list", "/game/partyQuest", "game:quest:list",
        "/management/content", "game:content:list", "/management/products", "game:product:list",
        "/management/orders", "game:order:list", "/system/access", INTERNAL,
        "/system/audit", "system:audit:list"
    );

    public static AdminPermissions from(List<Map<String,Object>> rows) {
        Set<String> roles = new TreeSet<>();
        Set<String> permissions = new TreeSet<>();
        for (Map<String,Object> row : rows) {
            roles.add((String) row.get("roleKey"));
            if (row.get("permissionKey") instanceof String key && ASSIGNABLE.contains(key)) permissions.add(key);
        }
        if (roles.contains("root")) permissions.add(ROOT);
        return new AdminPermissions(Set.copyOf(roles), Set.copyOf(permissions));
    }

    public boolean can(String permission) {
        return !roles.isEmpty() && (permission.isEmpty() || permissions.contains(ROOT) || permissions.contains(permission));
    }

    public List<String> menus() {
        return MENUS.keySet().stream().filter(path -> can(MENUS.get(path))).sorted().toList();
    }

    // Editing, approval and fulfillment all require the corresponding list for context.
    public static boolean valid(Set<String> keys) {
        if (!ASSIGNABLE.containsAll(keys)) return false;
        for (String key : keys) {
            if (key.equals("system:audit:list") || key.endsWith(":list")) continue;
            String required = key.equals("game:character:query") ? "game:account:list" :
                key.substring(0, key.lastIndexOf(':')) + ":list";
            if (!keys.contains(required)) return false;
        }
        return true;
    }
}
