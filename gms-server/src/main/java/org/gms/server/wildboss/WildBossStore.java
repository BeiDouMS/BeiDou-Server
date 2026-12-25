/*
 * BeiDou-Server — 野外 Boss 管理运行时数据访问（JDBC，沿用 DatabaseConnection 风格）。
 * Copyright (C) 2026 BeiDou-Server contributors
 * AGPL-3.0
 */
package org.gms.server.wildboss;

import org.gms.dao.model.StoreRow;
import org.gms.service.persistence.WildBossDataService;
import org.gms.util.DatabaseConnection;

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
        try (var store = WildBossDataService.open()) {
            store.upsertStateInsertWildBossState(worldId, channelId, defKey, status, mobObjectId, hp, maxHp, nextSpawnAt, lastKillAt, lastKillerCid, lastKillerName);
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
        try (var store = WildBossDataService.open()) {
            store.connection().setAutoCommit(false);
            try {
                var pending = new ArrayList<WildBossDataService.InsertKillInsertWildBossKillRow>();
                for (KillParticipant p : participants) {
                    pending.add(new WildBossDataService.InsertKillInsertWildBossKillRow(worldId, channelId, defKey, mobId, killerCid, killerName, partyId, p.cid(), p.name(), p.damage(), p.mvp() ? 1 : 0, killedAt, respawnAt));
                }
                store.insertKillInsertWildBossKillBatch(pending);
                store.connection().commit();
            } catch (SQLException | RuntimeException | Error failure) {
                try {
                    store.connection().rollback();
                } catch (SQLException rollback) {
                    failure.addSuppressed(rollback);
                }
                throw failure;
            }
        } catch (SQLException e) {
            throw new RuntimeException("wild_boss_kill insert failed: " + defKey, e);
        }
    }

    /** 按条件分页查询击杀流水，逐参与者贡献一并返回。 */
    public static List<KillRow> queryKills(KillQuery q) {
        List<KillRow> rows = new ArrayList<>();
        try (var store = WildBossDataService.open()) {
            List<Long> ids = new ArrayList<>();
            {
            {
                for (StoreRow rs : store.kills(q.worldId(), q.channelId(), q.defKey(), q.killerCid(), q.killerName(), q.partyId(), q.mvp(), q.from(), q.to(), q.offset(), q.limit())) {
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
                Map<Long, List<KillParticipant>> byId = new LinkedHashMap<>();
                {
                {
                for (StoreRow rs : store.participants(ids)) {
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
        try (var store = WildBossDataService.open()) {
            store.insertOpInsertWildBossOpLog(operator, opType, worldId, channelId, defKey, detail);
        } catch (SQLException e) {
            throw new RuntimeException("wild_boss_op_log insert failed", e);
        }
    }

    private WildBossStore() {
    }
}
