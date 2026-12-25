package org.gms.client;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.HexFormat;

/** 首次登录使用的一次性快照。只持有版本摘要，换线握手不走此路径。 */
final class InitialLogin {
    private static final String PROFILE = "SHA2(JSON_ARRAY(name, pin, pic, birthday, gender, characterslots, language), 256)";
    static final String LOOKUP = """
            SELECT id, password, gender, banned, pin, pic, characterslots, tos, language, loggedin, lastlogin, birthday,
            """ + PROFILE + " AS profile_version FROM accounts WHERE name = ?";
    private static final String GUARD = """
             WHERE id = ? AND loggedin = 0 AND banned = 0
               AND (tempban IS NULL OR tempban <= CURRENT_TIMESTAMP)
               AND SHA2(CONVERT(password USING utf8mb4), 256) = ? AND
            """ + PROFILE + " = ?";
    static final String CLAIM = "UPDATE accounts SET loggedin = 2, lastlogin = ? " + GUARD;
    static final String MIGRATE = "UPDATE accounts SET password = ? " + GUARD;
    private final int accountId;
    private final String passwordVersion;
    private final String profileVersion;

    InitialLogin(int accountId, String verifiedPassword, String profileVersion) {
        this.accountId = accountId;
        try {
            this.passwordVersion = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(verifiedPassword.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
        this.profileVersion = profileVersion;
    }

    private void bind(PreparedStatement ps) throws SQLException {
        ps.setInt(2, accountId);
        ps.setString(3, passwordVersion);
        ps.setString(4, profileVersion);
    }

    boolean claim(Connection con, int currentId, long now) throws SQLException {
        if (accountId != currentId || accountId <= 0) return false;
        try (PreparedStatement ps = con.prepareStatement(CLAIM)) {
            ps.setTimestamp(1, new Timestamp(now));
            bind(ps);
            return ps.executeUpdate() == 1;
        }
    }

    boolean acceptTerms(Connection con, int currentId) throws SQLException {
        if (accountId != currentId || accountId <= 0) return false;
        try (PreparedStatement ps = con.prepareStatement("UPDATE accounts SET tos = ? " + GUARD + " AND tos = 0")) {
            ps.setInt(1, 1);
            bind(ps);
            return ps.executeUpdate() == 1;
        }
    }

    InitialLogin migrate(Connection con, int currentId, String newHash) throws SQLException {
        if (accountId != currentId || accountId <= 0) return null;
        try (PreparedStatement ps = con.prepareStatement(MIGRATE)) {
            ps.setString(1, newHash);
            bind(ps);
            if (ps.executeUpdate() != 1) return null;
            return new InitialLogin(accountId, newHash, profileVersion);
        }
    }

    // 只回收读取时那一代残留会话，不能在并发登录或换线完成后用旧快照清零。
    static boolean releaseStale(Connection con, int id, int state, Timestamp observed, long now) throws SQLException {
        if (state != Client.LOGIN_SERVER_TRANSITION && state != Client.LOGIN_LOGGEDIN) return false;
        if (observed != null && observed.getTime() + 30_000 >= now) return false;
        try (PreparedStatement ps = con.prepareStatement("""
                UPDATE accounts SET loggedin = 0, lastlogin = ?
                WHERE id = ? AND loggedin = ? AND lastlogin <=> ?
                """)) {
            ps.setTimestamp(1, new Timestamp(now));
            ps.setInt(2, id);
            ps.setInt(3, state);
            ps.setTimestamp(4, observed);
            return ps.executeUpdate() == 1;
        }
    }
}
