package org.gms.server.events.park;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import static org.gms.server.events.park.ParkCourse.*;

/** A run has one commit point, including every player's entitlement and account quota. */
final class ParkLedger {
    record Member(int account, int player, int level, long bonus) {}
    record Ticket(UUID run, LocalDate day, Member member, int item, int quantity) {
        boolean valid() {
            return run != null && day != null && member.account() > 0 && member.player() > 0
                    && validLevel(member.level()) && item == box(day) && quantity == BOX_COUNT
                    && (member.level() >= 275 && member.level() < 300 ? member.bonus() > 0 : member.bonus() == 0);
        }
    }

    private final DataSource db;

    ParkLedger(DataSource db) {
        this.db = db;
    }

    boolean installed() {
        try (Connection con = db.getConnection();
             var q = con.prepareStatement("SELECT r.run_id,p.claimed_at FROM monster_park_run r "
                     + "JOIN monster_park_reward p ON r.run_id=p.run_id WHERE 1=0");
             ResultSet rs = q.executeQuery()) {
            return !rs.next();
        } catch (SQLException ex) {
            return false;
        }
    }

    int count(int account, LocalDate day) throws SQLException {
        try (Connection con = db.getConnection()) {
            return count(con, account, day);
        }
    }

    private int count(Connection con, int account, LocalDate day) throws SQLException {
        try (var q = con.prepareStatement("SELECT COUNT(*),COALESCE(MAX(ordinal_no),0) FROM monster_park_reward "
                + "WHERE account_id=? AND clear_day=?")) {
            q.setInt(1, account);
            q.setDate(2, Date.valueOf(day));
            try (var rs = q.executeQuery()) {
                if (!rs.next() || rs.getInt(1) != rs.getInt(2)) throw new SQLException();
                return rs.getInt(1);
            }
        }
    }

    Ticket find(int account, int player) throws SQLException {
        try (Connection con = db.getConnection()) {
            return pending(con, account, player, false);
        }
    }

    static Ticket pending(Connection con, int account, int player, boolean lock) throws SQLException {
        try (var q = con.prepareStatement("SELECT run_id,clear_day,clear_level,bonus_exp,gift_id,gift_count "
                + "FROM monster_park_reward WHERE account_id=? AND character_id=? AND claimed_at IS NULL "
                + "ORDER BY clear_day,ordinal_no LIMIT 1" + (lock ? " FOR UPDATE" : ""))) {
            q.setInt(1, account);
            q.setInt(2, player);
            try (ResultSet rs = q.executeQuery()) {
                if (!rs.next()) return null;
                return new Ticket(UUID.fromString(rs.getString(1)), rs.getDate(2).toLocalDate(),
                        new Member(account, player, rs.getInt(3), rs.getLong(4)), rs.getInt(5), rs.getInt(6));
            }
        }
    }

    static void redeem(Connection con, Ticket ticket) throws SQLException {
        if (con.getAutoCommit()) throw new SQLException();
        try (var q = con.prepareStatement("UPDATE monster_park_reward SET claimed_at=CURRENT_TIMESTAMP(3) "
                + "WHERE run_id=? AND account_id=? AND character_id=? AND claimed_at IS NULL")) {
            q.setString(1, ticket.run().toString());
            q.setInt(2, ticket.member().account());
            q.setInt(3, ticket.member().player());
            requireOne(q);
        }
    }

    private static void requireOne(PreparedStatement statement) throws SQLException {
        if (statement.executeUpdate() != 1) throw new SQLException();
    }

    private static boolean lockOwner(Connection con, Member member) throws SQLException {
        // Lock the account, not just the character. All parties use the same lock order.
        try (var q = con.prepareStatement("SELECT id FROM accounts WHERE id=? FOR UPDATE")) {
            q.setInt(1, member.account());
            try (var rs = q.executeQuery()) {
                if (!rs.next() || rs.getInt(1) != member.account()) return false;
            }
        }
        try (var q = con.prepareStatement("SELECT accountid FROM characters WHERE id=? FOR UPDATE")) {
            q.setInt(1, member.player());
            try (var rs = q.executeQuery()) {
                return rs.next() && rs.getInt(1) == member.account();
            }
        }
    }

    boolean record(UUID id, int course, LocalDate day, List<Member> party, BooleanSupplier authorized)
            throws SQLException {
        var members = party.stream().sorted(Comparator.comparingInt(Member::account)).toList();
        if (course != SECOND || members.isEmpty() || members.size() > 6
                || members.stream().map(Member::account).distinct().count() != members.size()
                || members.stream().map(Member::player).distinct().count() != members.size()
                || members.stream().anyMatch(m -> !new Ticket(id, day, m, box(day), BOX_COUNT).valid())
                || !authorized.getAsBoolean()) return false;
        try (Connection con = db.getConnection()) {
            con.setAutoCommit(false);
            boolean committed = false;
            try {
                for (var member : members) if (!lockOwner(con, member)) return false;
                if (!authorized.getAsBoolean()) return false;
                try (var q = con.prepareStatement("INSERT INTO monster_park_run"
                        + "(run_id,course_id,clear_day,member_count) VALUES(?,?,?,?)")) {
                    q.setString(1, id.toString());
                    q.setInt(2, course);
                    q.setDate(3, Date.valueOf(day));
                    q.setInt(4, members.size());
                    requireOne(q);
                }
                for (var member : members) {
                    int used = count(con, member.account(), day);
                    if (used >= DAILY || pending(con, member.account(), member.player(), false) != null) return false;
                    try (var q = con.prepareStatement("INSERT INTO monster_park_reward"
                            + "(run_id,account_id,character_id,clear_day,ordinal_no,clear_level,bonus_exp,gift_id,gift_count)"
                            + " VALUES(?,?,?,?,?,?,?,?,?)")) {
                        q.setString(1, id.toString());
                        q.setInt(2, member.account());
                        q.setInt(3, member.player());
                        q.setDate(4, Date.valueOf(day));
                        q.setInt(5, used + 1);
                        q.setInt(6, member.level());
                        q.setLong(7, member.bonus());
                        q.setInt(8, box(day));
                        q.setInt(9, BOX_COUNT);
                        requireOne(q);
                    }
                }
                if (!authorized.getAsBoolean()) return false;
                con.commit();
                committed = true;
                return true;
            } finally {
                if (!committed) con.rollback();
            }
        }
    }
}
