package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.DefaultDates;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.GameLoginMapper;
import org.gms.util.DatabaseConnection;

import java.sql.SQLException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.TimeUnit;

/** 只签发当前频道会话的一次性现金房凭证。不保存生日或依赖登录时的 PIN/PIC 跳过配置。 */
final class CashTradeAuth {
    private CashTradeAuth() {}

    static final int TTL_MS = 20_000;
    private static final Map<Client, Approval> permits = new WeakHashMap<>();
    private static final Map<Integer, Attempts> limits = new HashMap<>();
    private static final long WINDOW = TimeUnit.MINUTES.toNanos(1);
    private static long lastSweep;

    record Approval(int account, int character, long session, long peerSession,
                    int operation, int target, long issuedAt) {
        boolean valid(Client client, Character peer, int action, int id) {
            return action == operation && id == target
                    && System.nanoTime() - issuedAt < TimeUnit.MILLISECONDS.toNanos(TTL_MS)
                    && client != null && client.getSessionId() == session && client.getAccID() == account
                    && client.getPlayer() != null && client.getPlayer().getId() == character
                    && client.getPlayer().getClient() == client
                    && peer != null && peer.getClient() != null && peer.getClient().getSessionId() == peerSession
                    && peer.getClient().getPlayer() == peer && peer.getClient().getAccID() != account;
        }
    }

    private record Attempts(long start, int count) {}

    // 账号级限频，重新登录、切换被邀请人都不重置失败次数。锁内只读写小表，不查库。
    private static synchronized boolean allow(int account, long now) {
        if (now - lastSweep >= WINDOW) {
            limits.values().removeIf(v -> now - v.start >= WINDOW);
            lastSweep = now;
        }
        Attempts previous = limits.get(account);
        if (previous == null || now - previous.start >= WINDOW) previous = new Attempts(now, 0);
        if (previous.count >= 5) return false;
        limits.put(account, new Attempts(previous.start, previous.count + 1));
        return true;
    }

    static boolean matches(GameLoginMapper.Session row, int input) {
        if (row == null || row.getState() != Client.LOGIN_LOGGEDIN || row.getBirthday() == null) return false;
        try {
            var expected = row.getBirthday().toLocalDate();
            var supplied = LocalDate.of(input / 10000, input / 100 % 100, input % 100);
            return supplied.getYear() >= 1900 && !supplied.isAfter(LocalDate.now())
                    && !supplied.equals(DefaultDates.getBirthday()) && supplied.equals(expected);
        } catch (DateTimeException invalid) {
            return false;
        }
    }

    static int verify(Client client, Character peer, int operation, int id, int input) {
        take(client);
        Character owner = client.getPlayer();
        int account = client.getAccID();
        if (account <= 0 || owner == null || peer == null || peer.getClient() == null
                || owner.getAccountId() != account || id <= 0 || (operation != 0 && operation != 4)) return 0;
        var permit = new Approval(account, owner.getId(), client.getSessionId(), peer.getClient().getSessionId(),
                operation, id, System.nanoTime());
        if (!permit.valid(client, peer, operation, id)) return 0;
        if (!allow(account, permit.issuedAt)) return 3;
        try (var con = DatabaseConnection.getConnection()) {
            var row = BorrowedMapper.call(con, GameLoginMapper.class, mapper -> mapper.session(account));
            if (row == null || row.getState() != Client.LOGIN_LOGGEDIN) return 0;
            if (row.getBirthday() == null || row.getBirthday().toLocalDate().equals(DefaultDates.getBirthday())) return 2;
            if (!matches(row, input)) return 0;
        } catch (SQLException | RuntimeException unavailable) {
            return 0;
        }
        if (!permit.valid(client, peer, operation, id)) return 0;
        synchronized (CashTradeAuth.class) {
            limits.remove(account);
            permits.put(client, permit);
        }
        return 1;
    }

    static synchronized Approval take(Client client) {
        return permits.remove(client);
    }
}
