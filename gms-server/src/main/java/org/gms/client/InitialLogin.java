package org.gms.client;

import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.GameLoginMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.HexFormat;

/** 首次登录使用的一次性快照。只持有版本摘要，换线握手不走此路径。 */
final class InitialLogin {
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

    boolean claim(Connection con, int currentId, long now) throws SQLException {
        if (accountId != currentId || accountId <= 0) return false;
        return BorrowedMapper.call(con, GameLoginMapper.class, mapper ->
                mapper.claim(accountId, passwordVersion, profileVersion, new Timestamp(now))) == 1;
    }

    boolean acceptTerms(Connection con, int currentId) throws SQLException {
        if (accountId != currentId || accountId <= 0) return false;
        return BorrowedMapper.call(con, GameLoginMapper.class, mapper ->
                mapper.acceptTerms(accountId, passwordVersion, profileVersion)) == 1;
    }

    InitialLogin migrate(Connection con, int currentId, String newHash) throws SQLException {
        if (accountId != currentId || accountId <= 0) return null;
        int changed = BorrowedMapper.call(con, GameLoginMapper.class, mapper ->
                mapper.migrate(accountId, passwordVersion, profileVersion, newHash));
        return changed == 1 ? new InitialLogin(accountId, newHash, profileVersion) : null;
    }

    // 只回收读取时那一代残留会话，不能在并发登录或换线完成后用旧快照清零。
    static boolean releaseStale(Connection con, int id, int state, Timestamp observed, long now) throws SQLException {
        if (state != Client.LOGIN_SERVER_TRANSITION && state != Client.LOGIN_LOGGEDIN) return false;
        if (observed != null && observed.getTime() + 30_000 >= now) return false;
        return BorrowedMapper.call(con, GameLoginMapper.class, mapper ->
                mapper.releaseStale(id, state, observed, new Timestamp(now))) == 1;
    }
}
