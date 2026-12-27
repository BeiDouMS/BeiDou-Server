package org.gms.server.mobvac;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.gms.util.DatabaseConnection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 聚灵磁珠（地图吸怪）持久化访问层（JDBC，对齐 WildBossStore / DatabaseConnection 风格）。
 * <p>当无 Spring/DB 上下文（如纯单元测试）时自动降级为内存存储，保证单测零外部依赖。</p>
 */
public final class MobVacStore {
    private static final Logger log = LoggerFactory.getLogger(MobVacStore.class);

    private static volatile MobVacGlobalConfig memGlobal = MobVacGlobalConfig.defaults();
    private static final Map<Long, MobVacUserRule> memRules = new ConcurrentHashMap<>();
    private static final AtomicLong memRuleSeq = new AtomicLong(1L);
    private static final List<AuditLogRow> memAuditLogs = new CopyOnWriteArrayList<>();
    private static final List<DetectLogRow> memDetectLogs = new CopyOnWriteArrayList<>();

    private MobVacStore() {
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AuditLogRow {
        private long id;
        private String eventType;
        private String actorType;
        private int accountId;
        private int characterId;
        private String characterName;
        private int channelId;
        private int mapId;
        private int anchorX;
        private int anchorY;
        private String policySource;
        private int durationMinutes;
        private String result;
        private String reason;
        private String detailJson;
        private LocalDateTime createdAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DetectLogRow {
        private long id;
        private String detectType;
        private int accountId;
        private int characterId;
        private String characterName;
        private int channelId;
        private int mapId;
        private int mobId;
        private int mobOid;
        private int fromX;
        private int fromY;
        private int toX;
        private int toY;
        private int distancePx;
        private int scoreDelta;
        private int scoreTotal;
        private String actionTaken;
        private String evidenceJson;
        private LocalDateTime createdAt;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PageResult<T> {
        private long total;
        private int page;
        private int pageSize;
        private List<T> records;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TargetLookup {
        private String targetType;
        private int targetId;
        private String targetName;
        private int accountId;
        private String accountName;
    }

    // ==================== 全局配置 ====================

    public static MobVacGlobalConfig loadGlobalConfig() {
        if (!DatabaseConnection.isAvailable()) {
            return memGlobal;
        }
        String sql = "SELECT global_enabled, access_mode, global_start_time, global_end_time, "
                + "global_duration_minutes, anchor_offset_x, gather_radius, portal_safe_radius, "
                + "toggle_cooldown_sec, afk_timeout_minutes, abort_on_elite_or_boss, forbidden_map_ids, "
                + "anticheat_enabled, anticheat_action, rollback_illegal_move, max_step_distance_px, "
                + "max_upward_jump_px, cluster_mob_threshold, range_tolerance_px, score_window_sec, "
                + "score_threshold, gm_exempt, updated_by, updated_at "
                + "FROM mob_vac_global_config WHERE id = 1";
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                MobVacGlobalConfig cfg = MobVacGlobalConfig.builder()
                        .globalEnabled(rs.getInt("global_enabled") == 1)
                        .accessMode(rs.getString("access_mode"))
                        .globalStartTime(toLdt(rs.getTimestamp("global_start_time")))
                        .globalEndTime(toLdt(rs.getTimestamp("global_end_time")))
                        .globalDurationMinutes(rs.getInt("global_duration_minutes"))
                        .anchorOffsetX(rs.getInt("anchor_offset_x"))
                        .gatherRadius(rs.getInt("gather_radius"))
                        .portalSafeRadius(rs.getInt("portal_safe_radius"))
                        .toggleCooldownSec(rs.getInt("toggle_cooldown_sec"))
                        .afkTimeoutMinutes(rs.getInt("afk_timeout_minutes"))
                        .abortOnEliteOrBoss(rs.getInt("abort_on_elite_or_boss") == 1)
                        .forbiddenMapIds(rs.getString("forbidden_map_ids"))
                        .anticheatEnabled(rs.getInt("anticheat_enabled") == 1)
                        .anticheatAction(rs.getString("anticheat_action"))
                        .rollbackIllegalMove(rs.getInt("rollback_illegal_move") == 1)
                        .maxStepDistancePx(rs.getInt("max_step_distance_px"))
                        .maxUpwardJumpPx(rs.getInt("max_upward_jump_px"))
                        .clusterMobThreshold(rs.getInt("cluster_mob_threshold"))
                        .rangeTolerancePx(rs.getInt("range_tolerance_px"))
                        .scoreWindowSec(rs.getInt("score_window_sec"))
                        .scoreThreshold(rs.getInt("score_threshold"))
                        .gmExempt(rs.getInt("gm_exempt") == 1)
                        .updatedBy(rs.getString("updated_by"))
                        .updatedAt(toLdt(rs.getTimestamp("updated_at")))
                        .build()
                        .sanitized();
                memGlobal = cfg;
                return cfg;
            }
        } catch (SQLException e) {
            log.warn("[MobVac] loadGlobalConfig failed, fallback to defaults: {}", e.getMessage());
        }
        return memGlobal;
    }

    public static MobVacGlobalConfig saveGlobalConfig(MobVacGlobalConfig input) {
        MobVacGlobalConfig cfg = input.sanitized();
        cfg.setUpdatedAt(LocalDateTime.now(MobVacPolicyEngine.SERVER_ZONE));
        memGlobal = cfg;
        if (!DatabaseConnection.isAvailable()) {
            return cfg;
        }
        String sql = "INSERT INTO mob_vac_global_config ("
                + "id, global_enabled, access_mode, global_start_time, global_end_time, "
                + "global_duration_minutes, anchor_offset_x, gather_radius, portal_safe_radius, "
                + "toggle_cooldown_sec, afk_timeout_minutes, abort_on_elite_or_boss, forbidden_map_ids, "
                + "anticheat_enabled, anticheat_action, rollback_illegal_move, max_step_distance_px, "
                + "max_upward_jump_px, cluster_mob_threshold, range_tolerance_px, score_window_sec, "
                + "score_threshold, gm_exempt, updated_by, updated_at"
                + ") VALUES (1,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,NOW()) "
                + "ON DUPLICATE KEY UPDATE "
                + "global_enabled=VALUES(global_enabled), access_mode=VALUES(access_mode), "
                + "global_start_time=VALUES(global_start_time), global_end_time=VALUES(global_end_time), "
                + "global_duration_minutes=VALUES(global_duration_minutes), anchor_offset_x=VALUES(anchor_offset_x), "
                + "gather_radius=VALUES(gather_radius), portal_safe_radius=VALUES(portal_safe_radius), "
                + "toggle_cooldown_sec=VALUES(toggle_cooldown_sec), afk_timeout_minutes=VALUES(afk_timeout_minutes), "
                + "abort_on_elite_or_boss=VALUES(abort_on_elite_or_boss), forbidden_map_ids=VALUES(forbidden_map_ids), "
                + "anticheat_enabled=VALUES(anticheat_enabled), anticheat_action=VALUES(anticheat_action), "
                + "rollback_illegal_move=VALUES(rollback_illegal_move), max_step_distance_px=VALUES(max_step_distance_px), "
                + "max_upward_jump_px=VALUES(max_upward_jump_px), cluster_mob_threshold=VALUES(cluster_mob_threshold), "
                + "range_tolerance_px=VALUES(range_tolerance_px), score_window_sec=VALUES(score_window_sec), "
                + "score_threshold=VALUES(score_threshold), gm_exempt=VALUES(gm_exempt), "
                + "updated_by=VALUES(updated_by), updated_at=NOW()";
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            int i = 1;
            ps.setInt(i++, cfg.isGlobalEnabled() ? 1 : 0);
            ps.setString(i++, cfg.getAccessMode());
            ps.setTimestamp(i++, toTs(cfg.getGlobalStartTime()));
            ps.setTimestamp(i++, toTs(cfg.getGlobalEndTime()));
            ps.setInt(i++, cfg.getGlobalDurationMinutes());
            ps.setInt(i++, cfg.getAnchorOffsetX());
            ps.setInt(i++, cfg.getGatherRadius());
            ps.setInt(i++, cfg.getPortalSafeRadius());
            ps.setInt(i++, cfg.getToggleCooldownSec());
            ps.setInt(i++, cfg.getAfkTimeoutMinutes());
            ps.setInt(i++, cfg.isAbortOnEliteOrBoss() ? 1 : 0);
            ps.setString(i++, cfg.getForbiddenMapIds());
            ps.setInt(i++, cfg.isAnticheatEnabled() ? 1 : 0);
            ps.setString(i++, cfg.getAnticheatAction());
            ps.setInt(i++, cfg.isRollbackIllegalMove() ? 1 : 0);
            ps.setInt(i++, cfg.getMaxStepDistancePx());
            ps.setInt(i++, cfg.getMaxUpwardJumpPx());
            ps.setInt(i++, cfg.getClusterMobThreshold());
            ps.setInt(i++, cfg.getRangeTolerancePx());
            ps.setInt(i++, cfg.getScoreWindowSec());
            ps.setInt(i++, cfg.getScoreThreshold());
            ps.setInt(i++, cfg.isGmExempt() ? 1 : 0);
            ps.setString(i, cfg.getUpdatedBy());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("mob_vac_global_config save failed", e);
        }
        return cfg;
    }

    // ==================== 个人名单规则 ====================

    public static List<MobVacUserRule> loadAllUserRules() {
        if (!DatabaseConnection.isAvailable()) {
            return new ArrayList<>(memRules.values());
        }
        String sql = "SELECT id, target_type, target_id, target_name, rule_mode, enabled, "
                + "window_mode, start_time, end_time, duration_mode, duration_minutes, "
                + "remark, created_by, updated_by, created_at, updated_at "
                + "FROM mob_vac_user_rule ORDER BY updated_at DESC, id DESC";
        List<MobVacUserRule> list = new ArrayList<>();
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(mapRule(rs));
            }
        } catch (SQLException e) {
            log.warn("[MobVac] loadAllUserRules failed: {}", e.getMessage());
        }
        return list;
    }

    public static MobVacUserRule saveUserRule(MobVacUserRule input) {
        MobVacUserRule rule = input.sanitized();
        if (rule.getTargetId() <= 0) {
            throw new IllegalArgumentException("targetId must be positive");
        }
        LocalDateTime now = LocalDateTime.now(MobVacPolicyEngine.SERVER_ZONE);
        if (!DatabaseConnection.isAvailable()) {
            Long id = rule.getId();
            if (id == null) {
                for (MobVacUserRule existing : memRules.values()) {
                    if (existing.getTargetType().equals(rule.getTargetType())
                            && existing.getTargetId() == rule.getTargetId()) {
                        id = existing.getId();
                        break;
                    }
                }
            }
            if (id == null) {
                id = memRuleSeq.getAndIncrement();
                rule.setCreatedAt(now);
            }
            rule.setId(id);
            rule.setUpdatedAt(now);
            memRules.put(id, rule);
            return rule;
        }
        String sql = "INSERT INTO mob_vac_user_rule ("
                + "target_type, target_id, target_name, rule_mode, enabled, window_mode, "
                + "start_time, end_time, duration_mode, duration_minutes, remark, created_by, updated_by"
                + ") VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?) "
                + "ON DUPLICATE KEY UPDATE "
                + "target_name=VALUES(target_name), rule_mode=VALUES(rule_mode), enabled=VALUES(enabled), "
                + "window_mode=VALUES(window_mode), start_time=VALUES(start_time), end_time=VALUES(end_time), "
                + "duration_mode=VALUES(duration_mode), duration_minutes=VALUES(duration_minutes), "
                + "remark=VALUES(remark), updated_by=VALUES(updated_by), updated_at=NOW()";
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            int i = 1;
            ps.setString(i++, rule.getTargetType());
            ps.setInt(i++, rule.getTargetId());
            ps.setString(i++, rule.getTargetName());
            ps.setString(i++, rule.getRuleMode());
            ps.setInt(i++, rule.isEnabled() ? 1 : 0);
            ps.setString(i++, rule.getWindowMode());
            ps.setTimestamp(i++, toTs(rule.getStartTime()));
            ps.setTimestamp(i++, toTs(rule.getEndTime()));
            ps.setString(i++, rule.getDurationMode());
            ps.setInt(i++, rule.getDurationMinutes());
            ps.setString(i++, rule.getRemark());
            ps.setString(i++, rule.getCreatedBy());
            ps.setString(i, rule.getUpdatedBy());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    rule.setId(keys.getLong(1));
                }
            }
            if (rule.getId() == null) {
                MobVacUserRule loaded = findRuleByTarget(con, rule.getTargetType(), rule.getTargetId());
                if (loaded != null) {
                    return loaded;
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("mob_vac_user_rule save failed", e);
        }
        rule.setUpdatedAt(now);
        return rule;
    }

    public static boolean deleteUserRule(long id) {
        if (!DatabaseConnection.isAvailable()) {
            return memRules.remove(id) != null;
        }
        String sql = "DELETE FROM mob_vac_user_rule WHERE id = ?";
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setLong(1, id);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new RuntimeException("mob_vac_user_rule delete failed: " + id, e);
        }
    }

    /** 后台添加个人名单时的账号/角色模糊联想查询。 */
    public static List<TargetLookup> lookupTargets(String targetType, String keyword, int limit) {
        List<TargetLookup> out = new ArrayList<>();
        if (!DatabaseConnection.isAvailable() || keyword == null || keyword.isBlank()) {
            return out;
        }
        int safeLimit = Math.max(1, Math.min(30, limit));
        String kw = keyword.trim();
        Integer numericId = null;
        try {
            numericId = Integer.parseInt(kw);
        } catch (NumberFormatException ignored) {
        }
        boolean isAccount = MobVacUserRule.TARGET_ACCOUNT.equalsIgnoreCase(targetType);
        String sql = isAccount
                ? "SELECT id, name FROM accounts WHERE name LIKE ? OR (? IS NOT NULL AND id = ?) ORDER BY id DESC LIMIT ?"
                : "SELECT c.id, c.name, c.accountid, a.name AS acc_name FROM characters c "
                  + "LEFT JOIN accounts a ON a.id = c.accountid "
                  + "WHERE c.name LIKE ? OR (? IS NOT NULL AND c.id = ?) ORDER BY c.id DESC LIMIT ?";
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, "%" + kw + "%");
            if (numericId == null) {
                ps.setNull(2, Types.INTEGER);
                ps.setNull(3, Types.INTEGER);
            } else {
                ps.setInt(2, numericId);
                ps.setInt(3, numericId);
            }
            ps.setInt(4, safeLimit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    if (isAccount) {
                        out.add(TargetLookup.builder()
                                .targetType(MobVacUserRule.TARGET_ACCOUNT)
                                .targetId(rs.getInt("id"))
                                .targetName(rs.getString("name"))
                                .accountId(rs.getInt("id"))
                                .accountName(rs.getString("name"))
                                .build());
                    } else {
                        out.add(TargetLookup.builder()
                                .targetType(MobVacUserRule.TARGET_CHARACTER)
                                .targetId(rs.getInt("id"))
                                .targetName(rs.getString("name"))
                                .accountId(rs.getInt("accountid"))
                                .accountName(rs.getString("acc_name"))
                                .build());
                    }
                }
            }
        } catch (SQLException e) {
            log.warn("[MobVac] lookupTargets failed: {}", e.getMessage());
        }
        return out;
    }

    // ==================== 审计日志 ====================

    public static void insertAuditLog(AuditLogRow row) {
        if (row.getCreatedAt() == null) {
            row.setCreatedAt(LocalDateTime.now(MobVacPolicyEngine.SERVER_ZONE));
        }
        if (!DatabaseConnection.isAvailable()) {
            memAuditLogs.add(0, row);
            return;
        }
        String sql = "INSERT INTO mob_vac_audit_log ("
                + "event_type, actor_type, account_id, character_id, character_name, channel_id, "
                + "map_id, anchor_x, anchor_y, policy_source, duration_minutes, result, reason, detail_json"
                + ") VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            int i = 1;
            ps.setString(i++, safeStr(row.getEventType(), 40));
            ps.setString(i++, safeStr(row.getActorType(), 16));
            ps.setInt(i++, row.getAccountId());
            ps.setInt(i++, row.getCharacterId());
            ps.setString(i++, safeStr(row.getCharacterName(), 64));
            ps.setInt(i++, row.getChannelId());
            ps.setInt(i++, row.getMapId());
            ps.setInt(i++, row.getAnchorX());
            ps.setInt(i++, row.getAnchorY());
            ps.setString(i++, safeStr(row.getPolicySource(), 32));
            ps.setInt(i++, row.getDurationMinutes());
            ps.setString(i++, safeStr(row.getResult(), 16));
            ps.setString(i++, safeStr(row.getReason(), 255));
            ps.setString(i, row.getDetailJson());
            ps.executeUpdate();
        } catch (SQLException e) {
            log.warn("[MobVac] insertAuditLog failed event={}: {}", row.getEventType(), e.getMessage());
        }
    }

    public static PageResult<AuditLogRow> queryAuditLogs(String eventType, String keyword,
                                                         Integer mapId, String result,
                                                         LocalDateTime from, LocalDateTime to,
                                                         int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(100, pageSize));
        if (!DatabaseConnection.isAvailable()) {
            return PageResult.<AuditLogRow>builder()
                    .total(memAuditLogs.size())
                    .page(safePage)
                    .pageSize(safeSize)
                    .records(new ArrayList<>(memAuditLogs))
                    .build();
        }
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();
        if (eventType != null && !eventType.isBlank()) {
            where.append(" AND event_type = ?");
            params.add(eventType.trim());
        }
        if (keyword != null && !keyword.isBlank()) {
            where.append(" AND (character_name LIKE ? OR reason LIKE ?)");
            String like = "%" + keyword.trim() + "%";
            params.add(like);
            params.add(like);
        }
        if (mapId != null && mapId > 0) {
            where.append(" AND map_id = ?");
            params.add(mapId);
        }
        if (result != null && !result.isBlank()) {
            where.append(" AND result = ?");
            params.add(result.trim());
        }
        if (from != null) {
            where.append(" AND created_at >= ?");
            params.add(toTs(from));
        }
        if (to != null) {
            where.append(" AND created_at <= ?");
            params.add(toTs(to));
        }

        long total = 0L;
        List<AuditLogRow> rows = new ArrayList<>();
        try (Connection con = DatabaseConnection.getConnection()) {
            try (PreparedStatement ps = con.prepareStatement("SELECT COUNT(1) FROM mob_vac_audit_log" + where)) {
                bindParams(ps, params);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        total = rs.getLong(1);
                    }
                }
            }
            String dataSql = "SELECT id, event_type, actor_type, account_id, character_id, character_name, "
                    + "channel_id, map_id, anchor_x, anchor_y, policy_source, duration_minutes, result, "
                    + "reason, detail_json, created_at FROM mob_vac_audit_log" + where
                    + " ORDER BY id DESC LIMIT ? OFFSET ?";
            try (PreparedStatement ps = con.prepareStatement(dataSql)) {
                int idx = bindParams(ps, params);
                ps.setInt(idx++, safeSize);
                ps.setInt(idx, (safePage - 1) * safeSize);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        rows.add(AuditLogRow.builder()
                                .id(rs.getLong("id"))
                                .eventType(rs.getString("event_type"))
                                .actorType(rs.getString("actor_type"))
                                .accountId(rs.getInt("account_id"))
                                .characterId(rs.getInt("character_id"))
                                .characterName(rs.getString("character_name"))
                                .channelId(rs.getInt("channel_id"))
                                .mapId(rs.getInt("map_id"))
                                .anchorX(rs.getInt("anchor_x"))
                                .anchorY(rs.getInt("anchor_y"))
                                .policySource(rs.getString("policy_source"))
                                .durationMinutes(rs.getInt("duration_minutes"))
                                .result(rs.getString("result"))
                                .reason(rs.getString("reason"))
                                .detailJson(rs.getString("detail_json"))
                                .createdAt(toLdt(rs.getTimestamp("created_at")))
                                .build());
                    }
                }
            }
        } catch (SQLException e) {
            log.warn("[MobVac] queryAuditLogs failed: {}", e.getMessage());
        }
        return PageResult.<AuditLogRow>builder()
                .total(total)
                .page(safePage)
                .pageSize(safeSize)
                .records(rows)
                .build();
    }

    // ==================== 反外挂检测取证日志 ====================

    public static void insertDetectLog(DetectLogRow row) {
        if (row.getCreatedAt() == null) {
            row.setCreatedAt(LocalDateTime.now(MobVacPolicyEngine.SERVER_ZONE));
        }
        if (!DatabaseConnection.isAvailable()) {
            memDetectLogs.add(0, row);
            return;
        }
        String sql = "INSERT INTO mob_vac_detect_log ("
                + "detect_type, account_id, character_id, character_name, channel_id, map_id, "
                + "mob_id, mob_oid, from_x, from_y, to_x, to_y, distance_px, score_delta, "
                + "score_total, action_taken, evidence_json"
                + ") VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            int i = 1;
            ps.setString(i++, safeStr(row.getDetectType(), 32));
            ps.setInt(i++, row.getAccountId());
            ps.setInt(i++, row.getCharacterId());
            ps.setString(i++, safeStr(row.getCharacterName(), 64));
            ps.setInt(i++, row.getChannelId());
            ps.setInt(i++, row.getMapId());
            ps.setInt(i++, row.getMobId());
            ps.setInt(i++, row.getMobOid());
            ps.setInt(i++, row.getFromX());
            ps.setInt(i++, row.getFromY());
            ps.setInt(i++, row.getToX());
            ps.setInt(i++, row.getToY());
            ps.setInt(i++, row.getDistancePx());
            ps.setInt(i++, row.getScoreDelta());
            ps.setInt(i++, row.getScoreTotal());
            ps.setString(i++, safeStr(row.getActionTaken(), 16));
            ps.setString(i, row.getEvidenceJson());
            ps.executeUpdate();
        } catch (SQLException e) {
            log.warn("[MobVac] insertDetectLog failed type={}: {}", row.getDetectType(), e.getMessage());
        }
    }

    public static PageResult<DetectLogRow> queryDetectLogs(String detectType, String actionTaken,
                                                           String keyword, Integer mapId,
                                                           LocalDateTime from, LocalDateTime to,
                                                           int page, int pageSize) {
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(100, pageSize));
        if (!DatabaseConnection.isAvailable()) {
            return PageResult.<DetectLogRow>builder()
                    .total(memDetectLogs.size())
                    .page(safePage)
                    .pageSize(safeSize)
                    .records(new ArrayList<>(memDetectLogs))
                    .build();
        }
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();
        if (detectType != null && !detectType.isBlank()) {
            where.append(" AND detect_type = ?");
            params.add(detectType.trim());
        }
        if (actionTaken != null && !actionTaken.isBlank()) {
            where.append(" AND action_taken = ?");
            params.add(actionTaken.trim());
        }
        if (keyword != null && !keyword.isBlank()) {
            where.append(" AND character_name LIKE ?");
            params.add("%" + keyword.trim() + "%");
        }
        if (mapId != null && mapId > 0) {
            where.append(" AND map_id = ?");
            params.add(mapId);
        }
        if (from != null) {
            where.append(" AND created_at >= ?");
            params.add(toTs(from));
        }
        if (to != null) {
            where.append(" AND created_at <= ?");
            params.add(toTs(to));
        }

        long total = 0L;
        List<DetectLogRow> rows = new ArrayList<>();
        try (Connection con = DatabaseConnection.getConnection()) {
            try (PreparedStatement ps = con.prepareStatement("SELECT COUNT(1) FROM mob_vac_detect_log" + where)) {
                bindParams(ps, params);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        total = rs.getLong(1);
                    }
                }
            }
            String dataSql = "SELECT id, detect_type, account_id, character_id, character_name, "
                    + "channel_id, map_id, mob_id, mob_oid, from_x, from_y, to_x, to_y, "
                    + "distance_px, score_delta, score_total, action_taken, evidence_json, created_at "
                    + "FROM mob_vac_detect_log" + where + " ORDER BY id DESC LIMIT ? OFFSET ?";
            try (PreparedStatement ps = con.prepareStatement(dataSql)) {
                int idx = bindParams(ps, params);
                ps.setInt(idx++, safeSize);
                ps.setInt(idx, (safePage - 1) * safeSize);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        rows.add(DetectLogRow.builder()
                                .id(rs.getLong("id"))
                                .detectType(rs.getString("detect_type"))
                                .accountId(rs.getInt("account_id"))
                                .characterId(rs.getInt("character_id"))
                                .characterName(rs.getString("character_name"))
                                .channelId(rs.getInt("channel_id"))
                                .mapId(rs.getInt("map_id"))
                                .mobId(rs.getInt("mob_id"))
                                .mobOid(rs.getInt("mob_oid"))
                                .fromX(rs.getInt("from_x"))
                                .fromY(rs.getInt("from_y"))
                                .toX(rs.getInt("to_x"))
                                .toY(rs.getInt("to_y"))
                                .distancePx(rs.getInt("distance_px"))
                                .scoreDelta(rs.getInt("score_delta"))
                                .scoreTotal(rs.getInt("score_total"))
                                .actionTaken(rs.getString("action_taken"))
                                .evidenceJson(rs.getString("evidence_json"))
                                .createdAt(toLdt(rs.getTimestamp("created_at")))
                                .build());
                    }
                }
            }
        } catch (SQLException e) {
            log.warn("[MobVac] queryDetectLogs failed: {}", e.getMessage());
        }
        return PageResult.<DetectLogRow>builder()
                .total(total)
                .page(safePage)
                .pageSize(safeSize)
                .records(rows)
                .build();
    }

    public static long countTodayDetections() {
        if (!DatabaseConnection.isAvailable()) {
            return memDetectLogs.size();
        }
        String sql = "SELECT COUNT(1) FROM mob_vac_detect_log WHERE created_at >= CURDATE()";
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getLong(1) : 0L;
        } catch (SQLException e) {
            return 0L;
        }
    }

    private static MobVacUserRule findRuleByTarget(Connection con, String targetType, int targetId) throws SQLException {
        String sql = "SELECT id, target_type, target_id, target_name, rule_mode, enabled, "
                + "window_mode, start_time, end_time, duration_mode, duration_minutes, "
                + "remark, created_by, updated_by, created_at, updated_at "
                + "FROM mob_vac_user_rule WHERE target_type = ? AND target_id = ?";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, targetType);
            ps.setInt(2, targetId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? mapRule(rs) : null;
            }
        }
    }

    private static MobVacUserRule mapRule(ResultSet rs) throws SQLException {
        return MobVacUserRule.builder()
                .id(rs.getLong("id"))
                .targetType(rs.getString("target_type"))
                .targetId(rs.getInt("target_id"))
                .targetName(rs.getString("target_name"))
                .ruleMode(rs.getString("rule_mode"))
                .enabled(rs.getInt("enabled") == 1)
                .windowMode(rs.getString("window_mode"))
                .startTime(toLdt(rs.getTimestamp("start_time")))
                .endTime(toLdt(rs.getTimestamp("end_time")))
                .durationMode(rs.getString("duration_mode"))
                .durationMinutes(rs.getInt("duration_minutes"))
                .remark(rs.getString("remark"))
                .createdBy(rs.getString("created_by"))
                .updatedBy(rs.getString("updated_by"))
                .createdAt(toLdt(rs.getTimestamp("created_at")))
                .updatedAt(toLdt(rs.getTimestamp("updated_at")))
                .build();
    }

    private static int bindParams(PreparedStatement ps, List<Object> params) throws SQLException {
        int idx = 1;
        for (Object p : params) {
            ps.setObject(idx++, p);
        }
        return idx;
    }

    private static Timestamp toTs(LocalDateTime ldt) {
        return ldt == null ? null : Timestamp.valueOf(ldt);
    }

    private static LocalDateTime toLdt(Timestamp ts) {
        return ts == null ? null : ts.toLocalDateTime();
    }

    private static String safeStr(String s, int maxLen) {
        if (s == null) {
            return "";
        }
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }
}
