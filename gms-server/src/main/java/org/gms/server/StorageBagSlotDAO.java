package org.gms.server;

import org.gms.dao.JdbcStatements;
import org.gms.util.DatabaseConnection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * 收纳背包「独立槽位上限」持久化 DAO（2026-12-01 功能扩展）。
 *
 * 底层逻辑：每个角色、每个标签（kind 0..4）拥有独立的 slotLimit，默认 5 格（一排 5 格），
 * 与主背包 slotLimit 彻底解耦。数据落在独立表 {@code storage_bag_slot}
 * （迁移 SQL：resources/db/extensions/storage_bag_slot.sql，头部已标注「已授权 DML」）。
 *
 * 降级策略（对齐 daily_gift_state / HexaDAO 范式）：表缺失或无行时返回默认值 5 并 WARN，
 * 不抛异常、不阻塞角色加载；运维执行迁移 SQL 后自动开始持久化。
 *
 * 本类只生成/读写 SQL，不执行 DDL/DML 建表 —— 建表由运维手动执行迁移脚本完成。
 */
public final class StorageBagSlotDAO {
    private static final Logger log = LoggerFactory.getLogger(StorageBagSlotDAO.class);

    /** 默认独立槽位上限：一排 5 格（2026-12-01 用户决策）。 */
    public static final int DEFAULT_SLOT_LIMIT = 5;

    /** 表缺失只警告一次，避免每次操作刷屏。 */
    private static volatile boolean schemaWarned = false;

    private StorageBagSlotDAO() {
    }

    /**
     * 读取指定角色 + 标签的独立槽位上限。
     *
     * @return 库内 slotLimit（>0）；无行 / 表缺失 / 异常时返回 {@link #DEFAULT_SLOT_LIMIT}
     */
    public static int loadSlotLimit(int characterId, int kind) {
        final String sql = JdbcStatements.sql(StorageBagSlotDAO.class, "loadSlotLimitSelectStorageBagSlot");
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, characterId);
            ps.setInt(2, kind);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    int limit = rs.getInt("slotLimit");
                    if (limit > 0) {
                        return limit;
                    }
                }
            }
        } catch (SQLException e) {
            warnSchemaOnce("load", e);
        }
        return DEFAULT_SLOT_LIMIT;
    }

    /**
     * 写入（UPSERT）指定角色 + 标签的独立槽位上限。
     *
     * @return 写库成功 true；表缺失 / 异常时 WARN 并返回 false（调用方据此决定回滚点券）
     */
    public static boolean saveSlotLimit(int characterId, int kind, int slotLimit) {
        final String sql = JdbcStatements.sql(StorageBagSlotDAO.class, "saveSlotLimitInsertStorageBagSlot");
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, characterId);
            ps.setInt(2, kind);
            ps.setInt(3, slotLimit);
            int affected = ps.executeUpdate();
            if (affected > 0) {
                log.info("[StorageBag] slot limit persisted char={} kind={} slotLimit={}",
                        characterId, kind, slotLimit);
                return true;
            }
            log.warn("[StorageBag] slot limit persist affected 0 rows char={} kind={} slotLimit={}",
                    characterId, kind, slotLimit);
            return false;
        } catch (SQLException e) {
            warnSchemaOnce("save", e);
            return false;
        }
    }

    /** 表缺失/结构不匹配时只 WARN 一次，附上原始异常便于运维定位。 */
    private static void warnSchemaOnce(String op, SQLException e) {
        if (!schemaWarned) {
            schemaWarned = true;
            log.warn("[StorageBag] storage_bag_slot {} failed — 迁移脚本未执行或表结构不匹配，"
                    + "当前降级使用默认 slotLimit={}。请运维执行 resources/db/extensions/storage_bag_slot.sql",
                    op, DEFAULT_SLOT_LIMIT, e);
        }
    }
}
