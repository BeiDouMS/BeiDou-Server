package com.ruoyi.web.controller.maple;

import com.ruoyi.common.utils.SecurityUtils;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Allow only the reviewed endpoint contracts. Never forward a client-supplied target. */
final class GameOperations
{
    private static final Map<String, List<Rule>> EXACT = new HashMap<>();
    private static final List<Rule> VARIABLE = new ArrayList<>();
    private static final Set<String> MENUS = new HashSet<>();

    record Rule(String slug, String action, String method, String path, Pattern pattern)
    {
        boolean allowed(Collection<String> permissions)
        {
            String prefix = "maple:" + slug + ":";
            if (permissions == null || !SecurityUtils.hasPermi(permissions, prefix + "open")) return false;
            if ("list".equals(action)) return true;
            if (!SecurityUtils.hasPermi(permissions, prefix + action)) return false;
            return switch (slug + ":" + action)
            {
                case "products:publish" -> SecurityUtils.hasPermi(permissions, prefix + "edit");
                case "cdk:export" -> SecurityUtils.hasPermi(permissions, prefix + "codes");
                case "quests:retry" -> SecurityUtils.hasPermi(permissions, prefix + "artisan");
                default -> true;
            };
        }

        int businessType()
        {
            return switch (action)
            {
                case "remove" -> 3;
                case "add" -> 1;
                case "edit", "equipment", "toggle", "start", "stop", "ban", "unban", "reset",
                     "grant", "retry", "receive", "review", "deliver", "roles", "assign" -> 2;
                case "publish" -> path.endsWith("/importYml") ? 6 : 2;
                case "export" -> 5;
                default -> 0;
            };
        }
    }

    static
    {
        load("/maple/operations.tsv");
        load("/maple/native-actions.tsv");
    }

    private static void load(String resource)
    {
        var stream = GameOperations.class.getResourceAsStream(resource);
        if (stream == null) throw new IllegalStateException("Missing game operation contract");
        try (var rows = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8)))
        {
            String line;
            while ((line = rows.readLine()) != null)
            {
                String[] fields = line.split("\\t");
                if (fields.length != 5) throw new IllegalStateException("Invalid game operation contract");
                String path = fields[3];
                MENUS.add("maple:" + fields[0] + ":open");
                if (path.contains("{"))
                {
                    StringBuilder pattern = new StringBuilder();
                    for (String part : path.substring(1).split("/"))
                    {
                        pattern.append('/').append(switch (part)
                        {
                            case "{accountId}" -> "[1-9][0-9]{0,9}";
                            case "{orderNo}" -> "[A-Za-z0-9_-]{1,64}";
                            case "{category}" -> "[a-zA-Z][a-zA-Z0-9_-]{0,39}";
                            case "{taskId}" -> "[a-zA-Z0-9_-]{1,80}";
                            case "{id}", "{configId}", "{schemeId}", "{rewardId}", "{itemId}", "{skillId}",
                                 "{objectId}" -> "[0-9]{1,19}";
                            default -> Pattern.quote(part);
                        });
                    }
                    VARIABLE.add(new Rule(fields[0], fields[1], fields[2], path, Pattern.compile(pattern.toString())));
                }
                else
                {
                    EXACT.computeIfAbsent(fields[2] + " " + path, ignored -> new ArrayList<>())
                            .add(new Rule(fields[0], fields[1], fields[2], path, null));
                }
            }
        }
        catch (IOException e)
        {
            throw new ExceptionInInitializerError(e);
        }
    }

    static boolean anyMenu(Collection<String> permissions)
    {
        return MENUS.stream().anyMatch(menu -> SecurityUtils.hasPermi(permissions, menu));
    }

    /** Retain the matching template on a denial for safe, query-free audit logging. */
    static Rule match(Collection<String> permissions, String method, String path)
    {
        var exact = EXACT.get(method + " " + path);
        if (exact != null)
        {
            for (Rule rule : exact) if (rule.allowed(permissions)) return rule;
            return exact.get(0);
        }
        Rule found = null;
        for (Rule rule : VARIABLE)
        {
            if (rule.method().equals(method) && rule.pattern().matcher(path).matches())
            {
                if (rule.allowed(permissions)) return rule;
                found = rule;
            }
        }
        return found;
    }

    private GameOperations() {}
}
