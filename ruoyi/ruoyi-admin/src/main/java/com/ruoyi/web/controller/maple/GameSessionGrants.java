package com.ruoyi.web.controller.maple;

import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.system.service.ISysMenuService;
import com.ruoyi.system.service.ISysUserService;
import java.util.HashSet;
import java.util.Set;
import org.springframework.stereotype.Component;

/** An active Redis session may predate staff suspension, role removal or a changed menu. */
@Component
class GameSessionGrants
{
    private final ISysUserService users;
    private final ISysMenuService menus;

    GameSessionGrants(ISysUserService users, ISysMenuService menus)
    {
        this.users = users;
        this.menus = menus;
    }

    Set<String> current(LoginUser session)
    {
        if (session.getUserId() == null || session.getPermissions() == null) return Set.of();
        var user = users.selectUserById(session.getUserId());
        if (user == null || !"0".equals(user.getStatus()) || !"0".equals(user.getDelFlag())
                || !session.getUsername().equals(user.getUserName())) return Set.of();
        if (user.isAdmin()) return session.getPermissions();
        var active = new HashSet<>(menus.selectMenuPermsByUserId(user.getUserId()));
        if (!session.getPermissions().contains("*:*:*")) active.retainAll(session.getPermissions());
        return active;
    }
}
