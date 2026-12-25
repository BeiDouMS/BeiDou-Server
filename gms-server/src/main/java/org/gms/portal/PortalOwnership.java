package org.gms.portal;

import lombok.RequiredArgsConstructor;
import org.gms.dao.mapper.PortalPlayerMapper;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import static org.gms.portal.PortalErrors.reject;

/** 只信任玩家认证链放入的账号 ID。角色 ID 即便由服务器保存，执行发货前也要重验归属。 */
@Service
@RequiredArgsConstructor
public class PortalOwnership {
    private final PortalPlayerMapper mapper;

    public int accountId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth.getAuthorities().stream()
                .noneMatch(role -> "ROLE_PORTAL".equals(role.getAuthority()))) {
            throw reject(401, "session");
        }
        try {
            int id = Integer.parseInt(auth.getName());
            if (id > 0) return id;
        } catch (NumberFormatException ignored) {
            // Invalid name or a non-player principal.
        }
        throw reject(401, "session");
    }

    public int requireCharacter(int cid) {
        int id = accountId();
        if (!owns(id, cid)) throw reject(404, "owner");
        return id;
    }

    public boolean owns(int accountId, int cid) {
        return accountId > 0 && cid > 0 && mapper.owns(accountId, cid);
    }
}
