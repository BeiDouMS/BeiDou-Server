/*
 * BeiDou-Server — 远征 Boss 管理查询（只读 JDBC，风格对齐 WildBossStore）
 * 2026-12-08
 */
package org.gms.server.expeditions;

import org.gms.dao.model.StoreRow;
import org.gms.service.persistence.ExpeditionBossQueryDataService;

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
        List<UsageRow> out = new ArrayList<>();
        try (var store = ExpeditionBossQueryDataService.open()) {
            {
                for (StoreRow rs : store.queryUsage(worldId, bossType, cid, name, weekly, offset, limit, new Timestamp(ExpeditionBossLog.getCycleBoundary(Boolean.TRUE.equals(weekly)).getTimeInMillis()))) {
                    String type = rs.getString("bosstype");
                    int used = rs.getInt("used");
                    int lim = 0;
                    try {
                        ExpeditionBossLog.BossLogEntry e = ExpeditionBossLog.BossLogEntry.valueOf(type);
                        lim = e.entries();
                    } catch (Exception ignored) { }
                    out.add(new UsageRow(rs.getInt("characterid"), rs.getString("name"), type, Boolean.TRUE.equals(weekly), used, lim));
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
        List<KillRow> out = new ArrayList<>();
        try (var store = ExpeditionBossQueryDataService.open()) {
            {
                for (StoreRow rs : store.queryKills(worldId, channelId, expeditionType, bossName, leaderCid, leaderName, killerCid, killerName, mvpCid, from, to, offset, limit)) {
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
        List<EventRow> out = new ArrayList<>();
        try (var store = ExpeditionBossQueryDataService.open()) {
            {
                for (StoreRow rs : store.queryEvents(expeditionType, characterId, characterName, eventType, from, to, offset, limit)) {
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
        List<OpRow> out = new ArrayList<>();
        try (var store = ExpeditionBossQueryDataService.open()) {
            {
                for (StoreRow rs : store.queryOps(operator, expeditionType, from, to, offset, limit)) {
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
        List<StatRow> out = new ArrayList<>();
        try (var store = ExpeditionBossQueryDataService.open()) {
            {
                for (StoreRow rs : store.queryStats("boss".equalsIgnoreCase(groupBy), from, to)) {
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
