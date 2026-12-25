/*
 * BeiDou-Server — 远征 Boss 管理查询（只读 JDBC，风格对齐 WildBossStore）
 * 2026-12-08
 */
package org.gms.server.expeditions;

import org.gms.util.DatabaseConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 远征管理端只读查询：次数使用 / 击杀审计 / 事件审计 / 操作审计 / 统计。 */
public final class ExpeditionBossQueryStore {

    public record UsageRow(int characterId, String characterName, String bossType, boolean weekly,
                           int used, Integer limit) { }

    public record KillRow(long id, int worldId, int channelId, String expeditionType, int bossMobId,
                          String bossName, Integer leaderCid, String leaderName,
                          Timestamp startAt, Timestamp killAt, long durationMs,
                          int participantCount, int partyMemberCount,
                          Integer killerCid, String killerName, Integer mvpCid, String mvpName,
                          long mvpDamage, long totalDamage, String damageDetail) { }

    public record EventRow(long id, int worldId, int channelId, String expeditionType,
                           int characterId, String characterName, String eventType,
                           String detail, Timestamp eventAt) { }

    public record OpRow(long id, String operator, String opType, String expeditionType,
                        Integer targetCid, String detail, Timestamp opAt) { }

    public record StatRow(String key, long count, long avgDurationMs, long minDurationMs,
                          long maxDurationMs, long avgParticipants) { }

    /** 玩家已用次数（支持 cid 精确 + 名称模糊；DB 无角色名表关联走 characterid，名称从 characters 表取）。 */
    public static List<UsageRow> queryUsage(Integer worldId, String bossType, Integer cid,
                                            String name, Boolean weekly, int offset, int limit) {
        boolean w = Boolean.TRUE.equals(weekly);
        String table = w ? "bosslog_weekly" : "bosslog_daily";
        StringBuilder sql = new StringBuilder("select l.characterid, c.name, l.bosstype, count(*) as used "
                + "from " + table + " l left join characters c on c.id = l.characterid where 1=1 ");
        List<Object> args = new ArrayList<>();
        sql.append(" and l.attempttime >= ? ");
        args.add(new Timestamp(ExpeditionBossLog.getCycleBoundary(w).getTimeInMillis()));
        if (bossType != null && !bossType.isEmpty()) { sql.append(" and l.bosstype=? "); args.add(bossType); }
        if (cid != null && cid > 0) { sql.append(" and l.characterid=? "); args.add(cid); }
        if (name != null && !name.isEmpty()) { sql.append(" and c.name like ? "); args.add("%" + name + "%"); }
        sql.append(" group by l.characterid, l.bosstype order by used desc limit ?,? ");
        args.add(offset); args.add(limit);
        List<UsageRow> out = new ArrayList<>();
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql.toString())) {
            for (int i = 0; i < args.size(); i++) ps.setObject(i + 1, args.get(i));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String type = rs.getString("bosstype");
                    int used = rs.getInt("used");
                    int lim = 0;
                    try {
                        ExpeditionBossLog.BossLogEntry e = ExpeditionBossLog.BossLogEntry.valueOf(type);
                        lim = e.entries();
                    } catch (Exception ignored) { }
                    out.add(new UsageRow(rs.getInt("characterid"), rs.getString("name"), type, w, used, lim));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("expedition usage query failed", e);
        }
        return out;
    }

    /** 击杀审计查询（多维度筛选，逐条含 damage_detail JSON）。 */
    public static List<KillRow> queryKills(Integer worldId, Integer channelId, String expeditionType,
                                           String bossName, Integer leaderCid, String leaderName,
                                           Integer killerCid, String killerName, Integer mvpCid,
                                           Timestamp from, Timestamp to, int offset, int limit) {
        StringBuilder where = new StringBuilder(" where 1=1 ");
        List<Object> args = new ArrayList<>();
        if (worldId != null) { where.append(" and world_id=? "); args.add(worldId); }
        if (channelId != null) { where.append(" and channel_id=? "); args.add(channelId); }
        if (expeditionType != null && !expeditionType.isEmpty()) { where.append(" and expedition_type=? "); args.add(expeditionType); }
        if (bossName != null && !bossName.isEmpty()) { where.append(" and boss_name like ? "); args.add("%" + bossName + "%"); }
        if (leaderCid != null && leaderCid > 0) { where.append(" and leader_cid=? "); args.add(leaderCid); }
        if (leaderName != null && !leaderName.isEmpty()) { where.append(" and leader_name like ? "); args.add("%" + leaderName + "%"); }
        if (killerCid != null && killerCid > 0) { where.append(" and killer_cid=? "); args.add(killerCid); }
        if (killerName != null && !killerName.isEmpty()) { where.append(" and killer_name like ? "); args.add("%" + killerName + "%"); }
        if (mvpCid != null && mvpCid > 0) { where.append(" and mvp_cid=? "); args.add(mvpCid); }
        if (from != null) { where.append(" and kill_at>=? "); args.add(from); }
        if (to != null) { where.append(" and kill_at<=? "); args.add(to); }
        String sql = "select * from expedition_boss_kill_log " + where + " order by kill_at desc limit ?,?";
        args.add(offset); args.add(limit);
        List<KillRow> out = new ArrayList<>();
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            for (int i = 0; i < args.size(); i++) ps.setObject(i + 1, args.get(i));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new KillRow(rs.getLong("id"), rs.getInt("world_id"), rs.getInt("channel_id"),
                            rs.getString("expedition_type"), rs.getInt("boss_mob_id"), rs.getString("boss_name"),
                            (Integer) rs.getObject("leader_cid"), rs.getString("leader_name"),
                            rs.getTimestamp("start_at"), rs.getTimestamp("kill_at"), rs.getLong("duration_ms"),
                            rs.getInt("participant_count"), rs.getInt("party_member_count"),
                            (Integer) rs.getObject("killer_cid"), rs.getString("killer_name"),
                            (Integer) rs.getObject("mvp_cid"), rs.getString("mvp_name"),
                            rs.getLong("mvp_damage"), rs.getLong("total_damage"), rs.getString("damage_detail")));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("expedition kill query failed", e);
        }
        return out;
    }

    /** 事件审计查询。 */
    public static List<EventRow> queryEvents(String expeditionType, Integer characterId, String characterName,
                                             String eventType, Timestamp from, Timestamp to, int offset, int limit) {
        StringBuilder where = new StringBuilder(" where 1=1 ");
        List<Object> args = new ArrayList<>();
        if (expeditionType != null && !expeditionType.isEmpty()) { where.append(" and expedition_type=? "); args.add(expeditionType); }
        if (characterId != null && characterId > 0) { where.append(" and character_id=? "); args.add(characterId); }
        if (characterName != null && !characterName.isEmpty()) { where.append(" and character_name like ? "); args.add("%" + characterName + "%"); }
        if (eventType != null && !eventType.isEmpty()) { where.append(" and event_type=? "); args.add(eventType); }
        if (from != null) { where.append(" and event_at>=? "); args.add(from); }
        if (to != null) { where.append(" and event_at<=? "); args.add(to); }
        String sql = "select * from expedition_boss_event_log " + where + " order by event_at desc limit ?,?";
        args.add(offset); args.add(limit);
        List<EventRow> out = new ArrayList<>();
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            for (int i = 0; i < args.size(); i++) ps.setObject(i + 1, args.get(i));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new EventRow(rs.getLong("id"), rs.getInt("world_id"), rs.getInt("channel_id"),
                            rs.getString("expedition_type"), rs.getInt("character_id"), rs.getString("character_name"),
                            rs.getString("event_type"), rs.getString("detail"), rs.getTimestamp("event_at")));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("expedition event query failed", e);
        }
        return out;
    }

    /** GM 操作审计查询。 */
    public static List<OpRow> queryOps(String operator, String expeditionType, Timestamp from, Timestamp to,
                                       int offset, int limit) {
        StringBuilder where = new StringBuilder(" where 1=1 ");
        List<Object> args = new ArrayList<>();
        if (operator != null && !operator.isEmpty()) { where.append(" and operator like ? "); args.add("%" + operator + "%"); }
        if (expeditionType != null && !expeditionType.isEmpty()) { where.append(" and expedition_type=? "); args.add(expeditionType); }
        if (from != null) { where.append(" and op_at>=? "); args.add(from); }
        if (to != null) { where.append(" and op_at<=? "); args.add(to); }
        String sql = "select * from expedition_boss_op_log " + where + " order by op_at desc limit ?,?";
        args.add(offset); args.add(limit);
        List<OpRow> out = new ArrayList<>();
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            for (int i = 0; i < args.size(); i++) ps.setObject(i + 1, args.get(i));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new OpRow(rs.getLong("id"), rs.getString("operator"), rs.getString("op_type"),
                            rs.getString("expedition_type"), (Integer) rs.getObject("target_cid"),
                            rs.getString("detail"), rs.getTimestamp("op_at")));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("expedition op query failed", e);
        }
        return out;
    }

    /** 统计：按远征类型或 Boss 聚合击杀次数/耗时/参与人数。groupBy = type | boss。 */
    public static List<StatRow> queryStats(String groupBy, Timestamp from, Timestamp to) {
        String keyExpr = "boss".equalsIgnoreCase(groupBy) ? "boss_name" : "expedition_type";
        StringBuilder sql = new StringBuilder("select " + keyExpr + " as k, count(*) as cnt, "
                + "avg(duration_ms) as avg_ms, min(duration_ms) as min_ms, max(duration_ms) as max_ms, "
                + "avg(participant_count) as avg_p from expedition_boss_kill_log where 1=1 ");
        List<Object> args = new ArrayList<>();
        if (from != null) { sql.append(" and kill_at>=? "); args.add(from); }
        if (to != null) { sql.append(" and kill_at<=? "); args.add(to); }
        sql.append(" group by ").append(keyExpr).append(" order by cnt desc");
        List<StatRow> out = new ArrayList<>();
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql.toString())) {
            for (int i = 0; i < args.size(); i++) ps.setObject(i + 1, args.get(i));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new StatRow(rs.getString("k"), rs.getLong("cnt"),
                            (long) rs.getDouble("avg_ms"), rs.getLong("min_ms"), rs.getLong("max_ms"),
                            (long) rs.getDouble("avg_p")));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("expedition stats query failed", e);
        }
        return out;
    }

    private ExpeditionBossQueryStore() { }
}
