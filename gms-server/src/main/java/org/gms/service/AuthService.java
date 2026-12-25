package org.gms.service;

import lombok.RequiredArgsConstructor;
import org.gms.dao.entity.AccountsDO;
import org.gms.management.AccessService;
import org.gms.management.AdminSessions;
import org.gms.util.I18nUtil;
import org.gms.util.RequireUtil;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AuthService {
    private final AccountService accountService;
    private final AccessService access;
    private final AdminSessions sessions;
    private final Map<String, Integer> attempts = new HashMap<>();
    private long window;

    private synchronized boolean allow(String address) {
        long minute = System.currentTimeMillis() / 60000;
        if (minute != window) {
            window = minute;
            attempts.clear();
        }
        return (attempts.size() < 8192 || attempts.containsKey(address))
                && attempts.merge(address, 1, Integer::sum) <= 20;
    }

    private boolean valid(AccountsDO account, String password) {
        if (account == null || !Integer.valueOf(1).equals(account.getWebadmin()) ||
                !Boolean.FALSE.equals(account.getBanned()) ||
                (account.getTempban() != null && account.getTempban().getTime() > System.currentTimeMillis()) ||
                account.getPassword() == null || account.getPassword().length() < 2) return false;
        String stored = account.getPassword();
        if (stored.equals(password) && (stored.startsWith("$2") || stored.length() == 40 || stored.length() == 128)) return false;
        try {
            return accountService.checkPassword(password, account) && !access.permissions(account.getId()).roles().isEmpty();
        } catch (IllegalArgumentException malformedPassword) {
            return false;
        }
    }

    public Map<String, String> getToken(String name, String password, String address) {
        RequireUtil.requireTrue(allow(address), I18nUtil.getExceptionMessage("adminweb.rate"));
        String invalid = I18nUtil.getExceptionMessage("AuthService.account.or.password.error");
        RequireUtil.requireTrue(name != null && !name.isBlank() && name.length() <= 64 &&
                password != null && !password.isEmpty() && password.length() <= 128, invalid);
        AccountsDO account = accountService.findByName(name);
        RequireUtil.requireTrue(valid(account, password), invalid);
        return Map.of("token", sessions.issue(account.getId(), account.getName(), account.getPassword()));
    }

    public void logout(String header) {
        sessions.revoke(header.substring(7));
    }

    public Map<String, String> refreshToken(String header, UserDetailsImpl user) {
        String token = sessions.refresh(header.substring(7), user);
        RequireUtil.requireNotNull(token, I18nUtil.getExceptionMessage("adminweb.denied"));
        return Map.of("token", token);
    }
}
