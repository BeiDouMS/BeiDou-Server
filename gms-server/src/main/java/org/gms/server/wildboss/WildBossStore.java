/*
 * BeiDou-Server — 野外 Boss 管理运行时数据访问（JDBC，沿用 DatabaseConnection 风格）。
 * Copyright (C) 2026 BeiDou-Server contributors
 * AGPL-3.0
 */
package org.gms.server.wildboss;

import org.gms.dao.JdbcStatements;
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

/**
 * wild_boss_state / wild_boss_kill / wild_boss_op_log 三表的读写。
 * 不引入 MyBatis-Flex mapper（遗留游戏服线程里直接 JDBC，风格对齐 DailyCheckinStore）。
 */
public final class WildBossStore {

    /** 击杀明细：一次击杀一个参与者一行。 */
    public record KillParticipant(int cid, String name, long damage, boolean mvp) {
    }

    /** 击杀流水查询条件。 */
    public record KillQuery(Integer worldId, Integer channelId, String defKey,
                            Integer killerCid, String killerName, Long partyId, Boolean mvp,
                            Timestamp from, Timestamp to, int offset, int limit) {
    }

    /** 击杀记录查询行。 */
    public record KillRow(long id, int worldId, int channelId, String defKey, int mobId,
                          Integer killerCid, String killerName, Long partyId, Timestamp killedAt,
                          Timestamp respawnAt, List<KillParticipant> participants) {
    }

    // ---------- state ----------

    public static void upsertState(int worldId, int channelId, String defKey, String status,
                                   Integer mobObjectId, long hp, long maxHp, Timestamp nextSpawnAt,
                                   Timestamp lastKillAt, Integer lastKillerCid, String lastKillerName) {
        String sql = JdbcStatements.sql(WildBossStore.class, "upsertStateInsertWildBossState");
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, worldId);
            ps.setInt(2, channelId);
            ps.setString(3, defKey);
            ps.setString(4, status);
            if (mobObjectId == null) {
                ps.setNull(5, java.sql.Types.INTEGER);
            } else {
                ps.setInt(5, mobObjectId);
            }
            ps.setLong(6, hp);
            ps.setLong(7, maxHp);
            ps.setTimestamp(8, nextSpawnAt);
            ps.setTimestamp(9, lastKillAt);
            if (lastKillerCid == null) {
                ps.setNull(10, java.sql.Types.INTEGER);
            } else {
                ps.setInt(10, lastKillerCid);
            }
            ps.setString(11, lastKillerName);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("wild_boss_state upsert failed: " + defKey, e);
        }
    }

    // ---------- kill ----------

    /** 写入一次击杀：主行由每个参与者各写一行，同批共享 partyId。 */
    public static void insertKill(int worldId, int channelId, String defKey, int mobId,
                                  Integer killerCid, String killerName, Long partyId,
                                  Timestamp killedAt, Timestamp respawnAt,
                                  List<KillParticipant> participants) {
        String sql = JdbcStatements.sql(WildBossStore.class, "insertKillInsertWildBossKill");
        try (Connection con = DatabaseConnection.getConnection()) {
            con.setAutoCommit(false);
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                for (KillParticipant p : participants) {
                    ps.setInt(1, worldId);
                    ps.setInt(2, channelId);
                    ps.setString(3, defKey);
                    ps.setInt(4, mobId);
                    if (killerCid == null) {
                        ps.setNull(5, java.sql.Types.INTEGER);
                    } else {
                        ps.setInt(5, killerCid);
                    }
                    ps.setString(6, killerName);
                    if (partyId == null) {
                        ps.setNull(7, java.sql.Types.BIGINT);
                    } else {
                        ps.setLong(7, partyId);
                    }
                    ps.setInt(8, p.cid());
                    ps.setString(9, p.name());
                    ps.setLong(10, p.damage());
                    ps.setInt(11, p.mvp() ? 1 : 0);
                    ps.setTimestamp(12, killedAt);
                    ps.setTimestamp(13, respawnAt);
                    ps.addBatch();
                }
                ps.executeBatch();
                con.commit();
            } catch (SQLException e) {
                con.rollback();
                throw e;
            } finally {
                con.setAutoCommit(true);
            }
        } catch (SQLException e) {
            throw new RuntimeException("wild_boss_kill insert failed: " + defKey, e);
        }
    }

    /** 按条件分页查询击杀流水，逐参与者贡献一并返回。 */
    public static List<KillRow> queryKills(KillQuery q) {
        StringBuilder where = new StringBuilder(JdbcStatements.sql(WildBossStore.class, "queryKillsWhere11"));
        List<Object> args = new ArrayList<>();
        if (q.worldId() != null) { where.append(JdbcStatements.sql(WildBossStore.class, "queryKillsAndWorldId")); args.add(q.worldId()); }
        if (q.channelId() != null) { where.append(JdbcStatements.sql(WildBossStore.class, "queryKillsAndChannelId")); args.add(q.channelId()); }
        if (q.defKey() != null && !q.defKey().isEmpty()) { where.append(JdbcStatements.sql(WildBossStore.class, "queryKillsAndDefKey")); args.add(q.defKey()); }
        if (q.killerCid() != null) { where.append(JdbcStatements.sql(WildBossStore.class, "queryKillsAndKillerCid")); args.add(q.killerCid()); }
        // 2026-12-07：击杀者名称按模糊查询（ID 为精确匹配，见上一行)
        if (q.killerName() != null && !q.killerName().isEmpty()) { where.append(JdbcStatements.sql(WildBossStore.class, "queryKillsAndKillerNameLike")); args.add("%" + q.killerName() + "%"); }
        if (q.partyId() != null) { where.append(JdbcStatements.sql(WildBossStore.class, "queryKillsAndPartyId")); args.add(q.partyId()); }
        if (q.mvp() != null) { where.append(JdbcStatements.sql(WildBossStore.class, "queryKillsAndIsMvp")); args.add(q.mvp() ? 1 : 0); }
        if (q.from() != null) { where.append(JdbcStatements.sql(WildBossStore.class, "queryKillsAndKilledAt")); args.add(q.from()); }
        if (q.to() != null) { where.append(JdbcStatements.sql(WildBossStore.class, "queryKillsAndKilledAt2")); args.add(q.to()); }

        // 主行按 id 分组，参与者明细按 id 聚合
        String mainSql = JdbcStatements.sql(WildBossStore.class, "queryKillsSelectWildBossKill") + where
                + JdbcStatements.sql(WildBossStore.class, "queryKillsGroupById");
        List<KillRow> rows = new ArrayList<>();
        try (Connection con = DatabaseConnection.getConnection()) {
            List<Long> ids = new ArrayList<>();
            try (PreparedStatement ps = con.prepareStatement(mainSql)) {
                int i = 1;
                for (Object a : args) { ps.setObject(i++, a); }
                ps.setInt(i++, q.offset());
                ps.setInt(i, q.limit());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        long id = rs.getLong("id");
                        ids.add(id);
                        rows.add(new KillRow(id, rs.getInt("world_id"), rs.getInt("channel_id"),
                                rs.getString("def_key"), rs.getInt("mob_id"),
                                (Integer) rs.getObject("killer_cid"), rs.getString("killer_name"),
                                (Long) rs.getObject("party_id"), rs.getTimestamp("killed_at"),
                                rs.getTimestamp("respawn_at"), new ArrayList<>()));
                    }
                }
            }
            // 逐 id 查参与者（单次 in 查询，按 id 归组）
            if (!ids.isEmpty()) {
                StringBuilder in = new StringBuilder();
                for (int i = 0; i < ids.size(); i++) { if (i > 0) in.append(','); in.append('?'); }
                String partSql = JdbcStatements.sql(WildBossStore.class, "queryKillsSelectWildBossKill2") + in + JdbcStatements.sql(WildBossStore.class, "queryKillsOrderByIdParticipantDamageDesc");
                Map<Long, List<KillParticipant>> byId = new LinkedHashMap<>();
                try (PreparedStatement ps = con.prepareStatement(partSql)) {
                    for (int i = 0; i < ids.size(); i++) { ps.setLong(i + 1, ids.get(i)); }
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            byId.computeIfAbsent(rs.getLong("id"), k -> new ArrayList<>())
                                    .add(new KillParticipant(rs.getInt("participant_cid"),
                                            rs.getString("participant_name"), rs.getLong("participant_damage"),
                                            rs.getInt("is_mvp") == 1));
                        }
                    }
                }
                // KillRow 是 record，participants 不可变；重建带参与者明细的行
                List<KillRow> enriched = new ArrayList<>();
                for (KillRow r : rows) {
                    List<KillParticipant> ps = byId.getOrDefault(r.id(), new ArrayList<>());
                    enriched.add(new KillRow(r.id(), r.worldId(), r.channelId(), r.defKey(), r.mobId(),
                            r.killerCid(), r.killerName(), r.partyId(), r.killedAt(), r.respawnAt(), ps));
                }
                return enriched;
            }
        } catch (SQLException e) {
            throw new RuntimeException("wild_boss_kill query failed", e);
        }
        return rows;
    }

    // ---------- op log ----------

    public static void insertOp(String operator, String opType, Integer worldId, Integer channelId,
                                String defKey, String detail) {
        String sql = JdbcStatements.sql(WildBossStore.class, "insertOpInsertWildBossOpLog");
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, operator);
            ps.setString(2, opType);
            if (worldId == null) { ps.setNull(3, java.sql.Types.INTEGER); } else { ps.setInt(3, worldId); }
            if (channelId == null) { ps.setNull(4, java.sql.Types.INTEGER); } else { ps.setInt(4, channelId); }
            ps.setString(5, defKey);
            ps.setString(6, detail);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("wild_boss_op_log insert failed", e);
        }
    }

    private WildBossStore() {
    }
}
