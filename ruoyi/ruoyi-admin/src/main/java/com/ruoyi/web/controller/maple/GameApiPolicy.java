package com.ruoyi.web.controller.maple;

import java.util.Collection;
import java.util.Locale;
import java.util.regex.Pattern;
import com.ruoyi.common.utils.SecurityUtils;

/**
 * 若依菜单仅允许进入相应游戏模块。具体操作仍由游戏端 AdminPolicy 校验。
 * 匹配未经解码的完整方法和路径，新增游戏接口必须显式加入此清单。
 */
final class GameApiPolicy
{
    private static final Pattern ACCOUNT = Pattern.compile("GET /character/v1/account/[1-9][0-9]{0,9}");
    private static final String ORDER = "/management/v1/commerce/orders/[A-Za-z0-9_-]{1,64}/";
    private static final Pattern AUDIT = Pattern.compile("GET " + ORDER + "audit");
    private static final Pattern ACTION = Pattern.compile("POST " + ORDER + "(receive|review|deliver)");

    private enum Menu
    {
        WORKPLACE, ACCOUNTS, PLAYERS, INVENTORY, COMMANDS, QUESTS, GIFTS, CDK,
        CONTENT, PRODUCTS, ORDERS, ACCESS, AUDIT;

        private final String permission = "maple:" + name().toLowerCase(Locale.ROOT) + ":open";

        boolean allowed(Collection<String> permissions)
        {
            return SecurityUtils.hasPermi(permissions, permission);
        }
    }

    static boolean allowed(Collection<String> permissions, String method, String path)
    {
        if (permissions == null || permissions.isEmpty())
        {
            return false;
        }
        GameOperations.Rule rule = GameOperations.match(permissions, method, path);
        if (rule != null && rule.allowed(permissions)) return true;
        String operation = method + " " + path;
        return switch (operation)
        {
            case "POST /auth/v1/login", "DELETE /auth/v1/logout", "GET /auth/v1/refreshToken",
                 "GET /account/v1/info" -> anyMenu(permissions);
            case "GET /server/v1/version", "GET /server/v1/online" -> Menu.WORKPLACE.allowed(permissions);
            case "GET /account/v1", "POST /account/v1" -> Menu.ACCOUNTS.allowed(permissions);
            case "POST /character/v1/online/list", "POST /common/v1/getEquipmentInfoByItemId",
                 "GET /management/v1/grants/latest", "POST /management/v1/grants",
                 "POST /management/v1/grants/check" -> Menu.PLAYERS.allowed(permissions);
            case "GET /management/v1/inventory/characters", "GET /management/v1/inventory/items",
                 "POST /management/v1/inventory/edit", "POST /management/v1/inventory/remove",
                 "POST /management/v1/inventory/equipment" -> Menu.INVENTORY.allowed(permissions);
            case "POST /command/v1/getCommandListFromDB" -> Menu.COMMANDS.allowed(permissions);
            case "GET /partyQuest/v1/getChains", "GET /partyQuest/v1/getTargetList",
                 "POST /partyQuest/v1/getVisits", "POST /partyQuest/v1/setConfig" -> Menu.QUESTS.allowed(permissions);
            case "GET /management/v1/artisan/rules", "GET /management/v1/artisan/snapshot",
                 "GET /management/v1/artisan/audit", "GET /management/v1/artisan/simulate",
                 "POST /management/v1/artisan/retry" -> Menu.QUESTS.allowed(permissions);
            case "GET /management/v1/giftbags/list", "POST /management/v1/giftbags/create",
                 "POST /management/v1/giftbags/edit", "POST /management/v1/giftbags/toggle",
                 "POST /management/v1/giftbags/remove" -> Menu.GIFTS.allowed(permissions);
            case "POST /management/v1/cdk/list", "POST /management/v1/cdk/bags", "POST /management/v1/cdk/create",
                 "POST /management/v1/cdk/remove", "POST /management/v1/cdk/codes",
                 "POST /management/v1/cdk/export" -> Menu.CDK.allowed(permissions);
            case "GET /management/v1/content/list", "POST /management/v1/content/save",
                 "POST /management/v1/content/delete", "POST /management/v1/content/publish" -> Menu.CONTENT.allowed(permissions);
            case "GET /management/v1/commerce/products", "POST /management/v1/commerce/products" -> Menu.PRODUCTS.allowed(permissions);
            case "GET /management/v1/commerce/orders", "GET /management/v1/commerce/reconciliation" -> Menu.ORDERS.allowed(permissions);
            case "GET /management/v1/access/directory", "POST /management/v1/access/roles",
                 "POST /management/v1/access/assign" -> Menu.ACCESS.allowed(permissions);
            case "GET /management/v1/access/audit" -> Menu.AUDIT.allowed(permissions);
            default -> (ACCOUNT.matcher(operation).matches() && Menu.ACCOUNTS.allowed(permissions))
                    || ((AUDIT.matcher(operation).matches() || ACTION.matcher(operation).matches())
                            && Menu.ORDERS.allowed(permissions));
        };
    }

    private static boolean anyMenu(Collection<String> permissions)
    {
        for (Menu menu : Menu.values())
        {
            if (menu.allowed(permissions))
            {
                return true;
            }
        }
        return GameOperations.anyMenu(permissions);
    }

    private GameApiPolicy()
    {
    }
}
