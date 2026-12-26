/*
 * BeiDou-Server — 远征 Boss 击杀审计落库（JDBC，风格对齐 WildBossStore）。
 * Copyright (C) 2026 BeiDou-Server contributors
 * AGPL-3.0
 */
package org.gms.server.expeditions;

import org.gms.service.persistence.ExpeditionBossAuditDataService;

import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Map;

/** expedition_boss_kill_log 写入。一次远征击杀写一行（幂等由 Expedition 侧保证）。 */
public final class ExpeditionBossAuditStore {
    /** 审计写入参数（字段与 V1.11.47 表一一对应）。 */
    public record AuditRow(
            int worldId, int channelId, String expeditionType, int bossMobId, String bossName,
            Integer leaderCid, String leaderName, long startAt, long killAt, long durationMs,
            int participantCount, int partyMemberCount, Integer killerCid, String killerName,
            Integer mvpCid, String mvpName, long mvpDamage, long totalDamage, String damageDetailJson
    ) {
    }

    public static void insert(AuditRow r) {
        try (var store = ExpeditionBossAuditDataService.open()) {
            int inserted = store.insertInsertExpeditionBossKillLog(r.worldId(), r.channelId(), r.expeditionType(),
                    r.bossMobId(), r.bossName(), r.leaderCid(), r.leaderName(), new Timestamp(r.startAt()),
                    new Timestamp(r.killAt()), r.durationMs(), r.participantCount(), r.partyMemberCount(),
                    r.killerCid(), r.killerName(), r.mvpCid(), r.mvpName(), r.mvpDamage(), r.totalDamage(), r.damageDetailJson());
            if (inserted != 1) throw new SQLException("expedition_boss_kill_log affected rows=" + inserted);
        } catch (SQLException e) {
            throw new RuntimeException("expedition_boss_kill_log insert failed: " + r.expeditionType(), e);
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
