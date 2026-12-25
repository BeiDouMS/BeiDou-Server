package org.gms.portal;

import org.gms.dao.entity.AccountsDO;
import org.gms.dao.mapper.PortalPlayerMapper;
import org.gms.service.AccountService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Locale;

import static org.gms.portal.PortalErrors.reject;

/** 玩家专用短期会话。只保存随机令牌摘要。单进程重启后由玩家重新登录。 */
@Service
public class PortalSessions {
    private static final long LIFETIME = Duration.ofHours(2).toMillis();
    private static final int MAX_SESSIONS = 16384;
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private final SecureRandom random = new SecureRandom();
    private final LinkedHashMap<String, Session> sessions = new LinkedHashMap<>();
    // 查询账号和校验口令期间不持锁。按账号记录失效序号，避免并发的旧校验在封禁后签发新票据。
    private final LinkedHashMap<Integer, Long> lastRevoked = new LinkedHashMap<>();
    private long revocation;
    private long oldestRetained;
    private final PortalPlayerMapper players;
    private final AccountService accounts;
    private final PortalLimits limits;
    private final Clock clock;

    private record Session(int accountId, String credentialStamp, long expiresAt) {}
    public record Ticket(String token, long expiresAt) {
        @Override public String toString() { return "Ticket[redacted]"; }
    }

    @Autowired
    public PortalSessions(PortalPlayerMapper players, AccountService accounts, PortalLimits limits) {
        this(players, accounts, limits, Clock.systemUTC());
    }

    PortalSessions(PortalPlayerMapper players, AccountService accounts, PortalLimits limits, Clock clock) {
        this.players = players;
        this.accounts = accounts;
        this.limits = limits;
        this.clock = clock;
    }

    public Ticket login(String username, String password, String remoteAddress) {
        limits.check("login-ip:" + remoteAddress, 30);
        String name = username == null ? "" : username.strip();
        if (name.isBlank() || name.codePointCount(0, name.length()) > 13
                || password == null || password.isBlank() || password.length() > 256) {
            throw reject(401, "login");
        }
        limits.check("login-name:" + digest(name.toLowerCase(Locale.ROOT)), 8);
        long started;
        synchronized (sessions) {
            started = revocation;
        }
        AccountsDO account = players.credentialsByName(name);
        if (!usable(account) || !matches(password, account)) throw reject(401, "login");

        byte[] secret = new byte[32];
        random.nextBytes(secret);
        String token = "plr_" + ENCODER.encodeToString(secret);
        long now = clock.millis();
        var session = new Session(account.getId(), stamp(account), now + LIFETIME);
        synchronized (sessions) {
            if (started < oldestRetained || lastRevoked.getOrDefault(session.accountId(), 0L) > started) {
                throw reject(401, "login");
            }
            while (!sessions.isEmpty() && sessions.firstEntry().getValue().expiresAt() <= now) {
                sessions.pollFirstEntry();
            }
            if (sessions.size() >= MAX_SESSIONS) throw reject(429, "rate");
            sessions.put(digest(token), session);
        }
        return new Ticket(token, session.expiresAt());
    }

    public Integer resolve(String rawToken) {
        if (rawToken == null || rawToken.length() != 47 || !rawToken.startsWith("plr_")) return null;
        String key = digest(rawToken);
        Session session;
        synchronized (sessions) {
            session = sessions.get(key);
            if (session == null) return null;
            if (session.expiresAt() <= clock.millis()) {
                sessions.remove(key);
                return null;
            }
        }
        // 查库不持会话锁。封禁、临时封禁、改密、注销均不等到下次登录才生效。
        AccountsDO account = players.credentialsById(session.accountId());
        synchronized (sessions) {
            if (sessions.get(key) != session) return null;
            if (session.expiresAt() <= clock.millis() || !usable(account) || !session.credentialStamp().equals(stamp(account))) {
                sessions.remove(key);
                return null;
            }
        }
        return session.accountId();
    }

    public void revoke(String rawToken) {
        if (rawToken == null) return;
        synchronized (sessions) {
            sessions.remove(digest(rawToken));
        }
    }

    /** 仅在账号维护事务提交后调用，同时失效该账号的所有玩家端会话。 */
    public void revokeAccount(int accountId) {
        synchronized (sessions) {
            sessions.values().removeIf(session -> session.accountId() == accountId);
            lastRevoked.putLast(accountId, ++revocation);
            if (lastRevoked.size() > MAX_SESSIONS) {
                oldestRetained = lastRevoked.pollFirstEntry().getValue();
            }
        }
    }

    private boolean usable(AccountsDO account) {
        return account != null && account.getId() != null && account.getId() > 0
                && Boolean.FALSE.equals(account.getBanned())
                && (account.getTempban() == null || account.getTempban().getTime() <= clock.millis())
                && account.getPassword() != null && account.getPassword().length() >= 2;
    }

    private boolean matches(String password, AccountsDO account) {
        String stored = account.getPassword();
        // 旧工具也兼容历史明文，编码后的口令本身不可作为登录口令使用。
        if (stored.equals(password) && (stored.startsWith("$2") || stored.length() == 40 || stored.length() == 128)) {
            return false;
        }
        try {
            return accounts.checkPassword(password, account);
        } catch (IllegalArgumentException malformedPassword) {
            return false;
        }
    }

    private static String stamp(AccountsDO account) {
        return digest(account.getName() + "\0" + account.getPassword());
    }

    private static String digest(String value) {
        try {
            return ENCODER.encodeToString(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
