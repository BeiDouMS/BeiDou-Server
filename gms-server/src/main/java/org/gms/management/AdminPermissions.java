package org.gms.management;

import java.util.*;

/** The identifiers here are contracts shared by the v1 endpoints, buttons and menu registry. */
public record AdminPermissions(Set<String> roles, Set<String> permissions) {
    public static final String ROOT = "*:*:*";
    public static final String INTERNAL = "system:owner:only";
    public static final Set<String> ASSIGNABLE = OperationRegistry.grants(Set.of(
        "game:inventory:list",
        "game:inventory:edit",
        "game:inventory:remove",
        "game:equipment:edit",
        "game:gift:list",
        "game:gift:add",
        "game:gift:edit",
        "game:gift:toggle",
        "game:gift:remove",
        "game:cdk:list",
        "game:cdk:add",
        "game:cdk:remove",
        "game:cdk:codes",
        "game:cdk:export",
        "game:account:edit", "game:account:reset", "game:account:ban", "game:account:unban", "game:account:remove",
        "game:account:list", "game:account:add", "game:character:query", "game:player:list",
        "game:command:list", "game:quest:list", "game:quest:edit",
        "game:artisan:list", "game:artisan:retry",
        "game:content:list", "game:content:edit", "game:content:remove", "game:content:publish",
        "game:product:list", "game:product:edit", "game:product:publish", "game:order:list",
        "game:order:receive", "game:order:review", "game:order:deliver",
        "game:order:reconcile", "system:audit:list"
    ));
    private static final Map<String, String> MENUS = OperationRegistry.menus(Map.ofEntries(
        Map.entry("/dashboard/workplace", ""),
        Map.entry("/account/list", "game:account:list"),
        Map.entry("/account/player", "game:player:list"),
        Map.entry("/game/commandInfo", "game:command:list"),
        Map.entry("/game/partyQuest", "game:quest:list"),
        Map.entry("/management/content", "game:content:list"),
        Map.entry("/management/products", "game:product:list"),
        Map.entry("/management/orders", "game:order:list"),
        Map.entry("/system/access", INTERNAL),
        Map.entry("/system/audit", "system:audit:list"),
        Map.entry("/game/inventory", "game:inventory:list"),
        Map.entry("/game/giftBag", "game:gift:list"),
        Map.entry("/game/cdk", "game:cdk:list")
    ));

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
        if (roles.isEmpty()) return false;
        if (permission.isEmpty() || permissions.contains(ROOT)) return true;
        return permissions.contains(permission) && permissions.containsAll(prerequisites(permission));
    }

    public List<String> menus() {
        return MENUS.keySet().stream().filter(path -> can(MENUS.get(path))).sorted().toList();
    }

    private static Set<String> prerequisites(String key) {
        return switch (key) {
            case "game:product:publish" -> Set.of("game:product:list", "game:product:edit");
            case "game:character:query" -> Set.of("game:account:list");
            case "game:artisan:list" -> Set.of("game:quest:list");
            case "game:artisan:retry" -> Set.of("game:quest:list", "game:artisan:list");
            case "game:equipment:edit" -> Set.of("game:inventory:list");
            case "game:cdk:export" -> Set.of("game:cdk:list", "game:cdk:codes");
            default -> key.endsWith(":list") ? Set.of() : Set.of(key.substring(0, key.lastIndexOf(':')) + ":list");
        };
    }

    public static boolean valid(Set<String> keys) {
        return ASSIGNABLE.containsAll(keys) && keys.stream().allMatch(k -> keys.containsAll(prerequisites(k)));
    }
}
