package com.ruoyi.web.controller.maple;

import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.system.service.impl.SysMenuServiceImpl;
import com.ruoyi.system.service.impl.SysUserServiceImpl;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GameSessionGrantsTest
{
    @Test void oldSessionLosesRemovedGrantsAndCannotPickUpNewGrants()
    {
        SysUser current = new SysUser(71L);
        current.setUserName("operator");
        current.setStatus("0");
        current.setDelFlag("0");
        var active = new java.util.HashSet<>(Set.of("maple:weather:open", "maple:weather:publish"));
        var grants = new GameSessionGrants(new SysUserServiceImpl() {
            @Override public SysUser selectUserById(Long id) { return current; }
        }, new SysMenuServiceImpl() {
            @Override public Set<String> selectMenuPermsByUserId(Long id) { return active; }
        });
        var session = new LoginUser();
        session.setUserId(71L);
        var operator = new SysUser(71L);
        operator.setUserName("operator");
        session.setUser(operator);
        session.setPermissions(Set.of("maple:weather:open", "maple:weather:edit"));
        assertEquals(Set.of("maple:weather:open"), grants.current(session));
        active.clear();
        assertTrue(grants.current(session).isEmpty());
        active.add("maple:weather:open");
        current.setStatus("1");
        assertTrue(grants.current(session).isEmpty());
        current.setStatus("0");
        current.setDelFlag("2");
        assertTrue(grants.current(session).isEmpty());
        current.setDelFlag("0");
        current.setUserName("renamed");
        assertTrue(grants.current(session).isEmpty());
    }
}
