package org.gms.management;

import org.gms.util.JwtUtils;
import org.gms.service.UserDetailsImpl;
import org.gms.service.UserDetailsServiceImpl;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;

/** A JWT is valid only for the lifetime of its local, revocable login. */
@Service
public class AdminSessions {
    private final Map<String, Login> active = new LinkedHashMap<>();
    private final JwtUtils jwt;
    private final UserDetailsServiceImpl users;
    private final int lifetime;
    private record Login(int id, String username, String credentialVersion, long expiry, String family) {}

    public AdminSessions(JwtUtils jwt, UserDetailsServiceImpl users, @Value("${jwt.duration}") int lifetime) {
        this.jwt = jwt;
        this.users = users;
        this.lifetime = lifetime;
    }

    private static String stamp(String password) {
        try {
            return Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256")
                    .digest(password.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    public synchronized String issue(int id, String username, String passwordStamp) {
        long now = System.currentTimeMillis();
        active.values().removeIf(login -> login.expiry() <= now);
        while (active.size() >= 4096) active.remove(active.keySet().iterator().next());
        String token = jwt.generateJwtToken(username);
        active.put(token, new Login(id, username, stamp(passwordStamp), now + lifetime, token));
        return token;
    }

    private synchronized Login find(String token) {
        Login login = active.get(token);
        if (login == null) return null;
        if (login.expiry() <= System.currentTimeMillis() || !jwt.validateJwtToken(token)) {
            active.remove(token);
            return null;
        }
        return login;
    }

    public UserDetailsImpl resolve(String token) {
        Login login = find(token);
        if (login == null) return null;
        var user = users.loadUserByUsername(login.username());
        if (!(user instanceof UserDetailsImpl admin) || login.id() != admin.getId() ||
                !login.credentialVersion().equals(stamp(admin.getPassword()))) {
            revoke(token);
            return null;
        }
        synchronized (this) {
            Login current = active.get(token);
            return current != null && current.family().equals(login.family()) ? admin : null;
        }
    }

    public synchronized String refresh(String token, UserDetailsImpl user) {
        Login login = find(token);
        if (login == null || login.id() != user.getId()) return null;
        if (login.expiry() - System.currentTimeMillis() > lifetime / 2) return token;
        // The legacy client refreshes several views at once. During a brief overlap
        // every request for the previous token must receive the same successor.
        for (var entry : active.entrySet()) {
            Login other = entry.getValue();
            if (other.family().equals(login.family()) && other.expiry() > login.expiry()) return entry.getKey();
        }
        long now = System.currentTimeMillis();
        String next = jwt.generateJwtToken(login.username());
        active.put(token, new Login(login.id(), login.username(), login.credentialVersion(),
                Math.min(login.expiry(), now + 15000), login.family()));
        active.put(next, new Login(login.id(), login.username(), login.credentialVersion(), now + lifetime, login.family()));
        active.values().removeIf(item -> item.expiry() <= now);
        return next;
    }

    public synchronized void revoke(String token) {
        Login session = active.get(token);
        if (session != null) active.values().removeIf(item -> item.family().equals(session.family()));
    }

    public synchronized void revokeUser(int id) {
        active.values().removeIf(login -> login.id() == id);
    }
}
