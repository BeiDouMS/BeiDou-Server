/*
 * BeiDou-Server — 远征事件/操作审计（JDBC，风格对齐 ExpeditionBossAuditStore）
 * 2026-12-08
 */
package org.gms.server.expeditions;

import org.gms.service.persistence.ExpeditionEventDataService;

import org.gms.util.I18nUtil;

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
        try (var store = ExpeditionEventDataService.open()) {
            store.logEventInsertExpeditionBossEventLog(worldId, channelId, expeditionType, cid, name, eventType, detail == null ? "" : detail);
        } catch (SQLException e) {
            org.slf4j.LoggerFactory.getLogger(ExpeditionEventStore.class)
                    .warn(I18nUtil.getLogMessage("Expedition.event.fail"), expeditionType, eventType, e.toString());
        }
    }

    public static void logOp(String operator, String opType, String expeditionType, Integer targetCid, String detail) {
        try (var store = ExpeditionEventDataService.open()) {
            store.logOpInsertExpeditionBossOpLog(operator, opType, expeditionType, targetCid, detail == null ? "" : detail);
        } catch (SQLException e) {
            org.slf4j.LoggerFactory.getLogger(ExpeditionEventStore.class)
                    .warn(I18nUtil.getLogMessage("Expedition.event.fail"), expeditionType, opType, e.toString());
        }
    }

    private ExpeditionEventStore() { }
}
