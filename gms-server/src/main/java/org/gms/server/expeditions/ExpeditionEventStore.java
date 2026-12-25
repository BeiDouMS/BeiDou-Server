/*
 * BeiDou-Server — 远征事件/操作审计（JDBC，风格对齐 ExpeditionBossAuditStore）
 * 2026-12-08
 */
package org.gms.server.expeditions;

import org.gms.dao.JdbcStatements;
import org.gms.util.DatabaseConnection;
import org.gms.util.I18nUtil;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

/** expedition_boss_event_log / expedition_boss_op_log 写入。 */
public final class ExpeditionEventStore {

    /** 事件类型常量。 */
    public static final String EV_ENTER = "ENTER";
    public static final String EV_EXIT = "EXIT";
    public static final String EV_TIMEOUT = "TIMEOUT";
    public static final String EV_KILL = "KILL";
    public static final String EV_FAIL = "FAIL";
    public static final String EV_JOIN = "JOIN";
    public static final String EV_LEAVE = "LEAVE";

    public static void logEvent(int worldId, int channelId, String expeditionType,
                                int cid, String name, String eventType, String detail) {
        String sql = JdbcStatements.sql(ExpeditionEventStore.class, "logEventInsertExpeditionBossEventLog");
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, worldId);
            ps.setInt(2, channelId);
            ps.setString(3, expeditionType);
            ps.setInt(4, cid);
            ps.setString(5, name);
            ps.setString(6, eventType);
            ps.setString(7, detail == null ? "" : detail);
            ps.executeUpdate();
        } catch (SQLException e) {
            org.slf4j.LoggerFactory.getLogger(ExpeditionEventStore.class)
                    .warn(I18nUtil.getLogMessage("Expedition.event.fail"), expeditionType, eventType, e.toString());
        }
    }

    public static void logOp(String operator, String opType, String expeditionType, Integer targetCid, String detail) {
        String sql = JdbcStatements.sql(ExpeditionEventStore.class, "logOpInsertExpeditionBossOpLog");
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, operator);
            ps.setString(2, opType);
            ps.setString(3, expeditionType);
            if (targetCid == null) { ps.setNull(4, java.sql.Types.INTEGER); } else { ps.setInt(4, targetCid); }
            ps.setString(5, detail == null ? "" : detail);
            ps.executeUpdate();
        } catch (SQLException e) {
            org.slf4j.LoggerFactory.getLogger(ExpeditionEventStore.class)
                    .warn(I18nUtil.getLogMessage("Expedition.event.fail"), expeditionType, opType, e.toString());
        }
    }

    private ExpeditionEventStore() { }
}
