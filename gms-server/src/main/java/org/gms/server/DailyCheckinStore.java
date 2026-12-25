/*
 * DailyCheckinStore — per-character 28-day check-in state in a STANDALONE table.
 *
 * Design (user decision 2026-11-18): DO NOT alter Character storage / the characters table.
 * State lives in table `checkin_state` (see server/sql/daily_checkin_standalone.sql, applied by the
 * operator). When that table is absent, the store degrades gracefully to in-memory only —
 * no exception, no character-load failure — so the feature runs out of the box and starts
 * persisting as soon as the operator applies the SQL.
 *
 * Fields: checkinDay (last claimed day this cycle), claimedMask (28-bit), lastClaimMs (epoch millis).
 */
package org.gms.server;

import org.gms.dao.JdbcStatements;
import org.gms.util.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class DailyCheckinStore {
    public static final int CYCLE_DAYS = 28;
    private static final long PERIOD_MS = 86_400_000L;   // 24h
    private static final long LAPSE_MS = 2L * PERIOD_MS; // >48h resets the cycle

    public static final class State {
        public int day = 0;
        public int claimedMask = 0;
        public long lastClaimMs = 0;

        /** Normalize for "now": returns claimable day (1..28) or 0 if on cooldown. Mutates cycle on lapse. */
        public int claimableNow() {
            if (lastClaimMs <= 0) { day = 0; claimedMask = 0; return 1; }
            long elapsed = System.currentTimeMillis() - lastClaimMs;
            if (elapsed < PERIOD_MS) return 0;                       // 24h cooldown
            if (elapsed >= LAPSE_MS || day >= CYCLE_DAYS) {          // lapsed or cycle done -> new cycle
                day = 0; claimedMask = 0; return 1;
            }
            return day + 1;
        }

        public void applyClaim(int d) {
            day = d;
            claimedMask |= (1 << (d - 1));
            lastClaimMs = System.currentTimeMillis();
        }

        public long cooldownSeconds() {
            if (lastClaimMs <= 0) return 0;
            long remain = (lastClaimMs + PERIOD_MS) - System.currentTimeMillis();
            return remain > 0 ? (remain + 999) / 1000 : 0;
        }
    }

    private static final DailyCheckinStore INSTANCE = new DailyCheckinStore();
    private final Map<Integer, State> memory = new ConcurrentHashMap<>();
    private volatile boolean tableUsable = true;   // probed lazily; flipped off on first SQL failure

    public static DailyCheckinStore get() { return INSTANCE; }

    private DailyCheckinStore() {}

    public State get(int charId) {
        State s = memory.get(charId);
        if (s != null) return s;
        s = load(charId);
        State prev = memory.putIfAbsent(charId, s);
        return prev != null ? prev : s;
    }

    /** Persist a claim; best-effort — a missing table never propagates. */
    public void save(int charId, State s) {
        if (!tableUsable) return;
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(
                     JdbcStatements.sql(DailyCheckinStore.class, "saveInsertCheckinState"))) {
            ps.setInt(1, charId);
            ps.setInt(2, s.day);
            ps.setInt(3, s.claimedMask);
            ps.setLong(4, s.lastClaimMs);
            ps.executeUpdate();
        } catch (SQLException e) {
            tableUsable = false;   // table missing or schema mismatch -> memory-only from now on
        }
    }

    private State load(int charId) {
        State s = new State();
        if (!tableUsable) return s;
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(
                     JdbcStatements.sql(DailyCheckinStore.class, "loadSelectCheckinState"))) {
            ps.setInt(1, charId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    s.day = rs.getInt("checkinDay");
                    s.claimedMask = rs.getInt("checkinClaimed");
                    s.lastClaimMs = rs.getLong("checkinLastClaim");
                }
            }
        } catch (SQLException e) {
            tableUsable = false;
        }
        return s;
    }
}
