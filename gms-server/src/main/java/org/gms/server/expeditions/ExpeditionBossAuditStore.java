/*
 * BeiDou-Server — 远征 Boss 击杀审计落库（JDBC，风格对齐 WildBossStore）。
 * Copyright (C) 2026 BeiDou-Server contributors
 * AGPL-3.0
 */
package org.gms.server.expeditions;

import org.gms.manager.ServerManager;
import org.gms.service.persistence.ExpeditionBossAuditDataService;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Map;

/** 一次远征击杀写一行。旧表只有自增主键，首次写和补账必须经过同一把 MySQL 锁。 */
public final class ExpeditionBossAuditStore {
    /** 审计写入参数（字段与 V1.11.47 表一一对应）。 */
    public record AuditRow(
            int worldId, int channelId, String expeditionType, int bossMobId, String bossName,
            Integer leaderCid, String leaderName, long startAt, long killAt, long durationMs,
            int participantCount, int partyMemberCount, Integer killerCid, String killerName,
            Integer mvpCid, String mvpName, long mvpDamage, long totalDamage, String damageDetailJson
    ) {
    }

    public static boolean insert(AuditRow row) {
        return ServerManager.getApplicationContext().getBean(ExpeditionBossAuditRetry.class).save(row);
    }

    /** true 仅表示本次新写成功。重复、断线后重放不能再触发通关通知。 */
    static boolean writeOnce(AuditRow r) {
        try (var store = ExpeditionBossAuditDataService.open()) {
            return writeOnce(store, r);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    // V1.11.47 两列都是 TIMESTAMP(0)。先截秒使驱动及不同 sql_mode 的舍入行为一致；
    // 原始毫秒差仍由 duration_ms 保留。open() 的独立短连接不借用战斗侧事务。
    static boolean writeOnce(ExpeditionBossAuditDataService store, AuditRow r) throws SQLException {
        Timestamp start = new Timestamp(r.startAt() / 1000 * 1000);
        Timestamp kill = new Timestamp(r.killAt() / 1000 * 1000);
        String key = "s9.ebk:" + r.worldId() + ":" + r.channelId() + ":" + r.bossMobId() + ":" + kill.getTime() / 1000;
        Connection con = store.connection();
        boolean auto = con.getAutoCommit();
        try (var ignored = AuditLock.acquire(store, key)) {
            try {
                boolean recorded = store.auditRecorded(r.worldId(), r.channelId(), r.expeditionType(), r.bossMobId(),
                        start, kill, r.durationMs(), r.leaderCid(), r.killerCid(), r.totalDamage());
                if (!recorded) {
                    int inserted = store.insertInsertExpeditionBossKillLog(r.worldId(), r.channelId(), r.expeditionType(),
                            r.bossMobId(), r.bossName(), r.leaderCid(), r.leaderName(), start, kill,
                            r.durationMs(), r.participantCount(), r.partyMemberCount(), r.killerCid(), r.killerName(),
                            r.mvpCid(), r.mvpName(), r.mvpDamage(), r.totalDamage(), r.damageDetailJson());
                    if (inserted != 1) throw new SQLException("expedition_boss_kill_log/" + inserted);
                }
                if (!auto) con.commit();
                return !recorded;
            } catch (SQLException | RuntimeException failure) {
                if (!auto) {
                    try {
                        con.rollback();
                    } catch (SQLException rollback) {
                        failure.addSuppressed(rollback);
                        invalidate(con, failure);
                    }
                }
                throw failure;
            }
        }
    }

    private record AuditLock(ExpeditionBossAuditDataService store, String key) implements AutoCloseable {
        static AuditLock acquire(ExpeditionBossAuditDataService store, String key) throws SQLException {
            Integer acquired;
            try {
                acquired = store.acquireAuditLock(key);
            } catch (SQLException | RuntimeException failure) {
                // 响应丢失时不能假定服务器未加锁。
                invalidate(store.connection(), failure);
                throw failure;
            }
            if (!Integer.valueOf(1).equals(acquired)) throw new SQLException("GET_LOCK/" + acquired);
            return new AuditLock(store, key);
        }

        @Override public void close() throws SQLException {
            try {
                Integer released = store.releaseAuditLock(key);
                if (!Integer.valueOf(1).equals(released)) throw new SQLException("RELEASE_LOCK/" + released);
            } catch (SQLException | RuntimeException failure) {
                invalidate(store.connection(), failure);
                throw failure;
            }
        }
    }

    private static void invalidate(Connection con, Throwable failure) {
        try {
            con.abort(Runnable::run);
        } catch (SQLException | RuntimeException abort) {
            failure.addSuppressed(abort);
        }
    }

    /** 极简 JSON 拼装（避免引入 fastjson 到遗留类）：[{cid,name,damage,isMvp,inParty}]。 */
    public static String buildDamageDetailJson(Map<Integer, Long> damage,
                                               Map<Integer, String> names,
                                               int mvpCid, java.util.Set<Integer> partyCids,
                                               long totalDamage) {
        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        for (Map.Entry<Integer, Long> e : damage.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            // 2026-12-08：逐人伤害占比（服务端算好保留2位，查询端直接展示；total=0时占比0）
            double ratio = totalDamage > 0 ? Math.round((e.getValue() * 10000.0 / totalDamage)) / 100.0 : 0.0;
            sb.append("{\"cid\":").append(e.getKey())
                    .append(",\"name\":\"").append(escape(names.getOrDefault(e.getKey(), "#" + e.getKey())))
                    .append("\",\"damage\":").append(e.getValue())
                    .append(",\"ratio\":").append(String.format(java.util.Locale.ROOT, "%.2f", ratio))
                    .append(",\"isMvp\":").append(e.getKey() == mvpCid)
                    .append(",\"inParty\":").append(partyCids.contains(e.getKey()))
                    .append('}');
        }
        return sb.append(']').toString();
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private ExpeditionBossAuditStore() {
    }
}
