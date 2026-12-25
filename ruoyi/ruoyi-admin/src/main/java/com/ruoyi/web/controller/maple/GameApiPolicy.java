package com.ruoyi.web.controller.maple;

import java.util.Collection;

/** Only explicit game operations may cross the RuoYi gateway. */
final class GameApiPolicy
{
    static boolean allowed(Collection<String> permissions, String method, String path)
    {
        if (permissions == null || permissions.isEmpty()) return false;
        return switch (method + " " + path)
        {
            case "POST /auth/v1/login", "DELETE /auth/v1/logout", "GET /auth/v1/refreshToken",
                 "GET /account/v1/info" -> GameOperations.anyMenu(permissions);
            default -> {
                var rule = GameOperations.match(permissions, method, path);
                yield rule != null && rule.allowed(permissions);
            }
        };
    }

    private GameApiPolicy() {}
}
