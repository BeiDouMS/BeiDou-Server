package org.gms.server;

import org.gms.dao.model.StoreRow;
import org.gms.service.persistence.StorageBagSlotDataService;

import org.gms.util.I18nUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.SQLException;

/**
 * 收纳背包「独立槽位上限」持久化 DAO（2026-12-01 功能扩展）。
 *
 * 底层逻辑：每个角色、每个标签（kind 0..4）拥有独立的 slotLimit，默认 5 格（一排 5 格），
 * 与主背包 slotLimit 彻底解耦。数据落在独立表 {@code storage_bag_slot}
 * （迁移 SQL：resources/db/extensions/storage_bag_slot.sql，头部已标注「已授权 DML」）。
 *
 * 仅成功查询且无记录时采用默认值。读取失败或容量异常必须终止操作，防止覆盖已有容量。
 *
 * 本类只生成/读写 SQL，不执行 DDL/DML 建表 —— 建表由运维手动执行迁移脚本完成。
 */
public final class StorageBagSlotDAO {
    private static final Logger log = LoggerFactory.getLogger(StorageBagSlotDAO.class);

    /** 默认独立槽位上限：一排 5 格（2026-12-01 用户决策）。 */
    public static final int DEFAULT_SLOT_LIMIT = 5;

    private StorageBagSlotDAO() {
    }

    /**
     * 读取指定角色 + 标签的独立槽位上限。
     *
     * @return 库内 slotLimit（>0）；无行时返回 {@link #DEFAULT_SLOT_LIMIT}
     * @throws IllegalStateException 查询失败、重复行或非法容量
     */
    public static int loadSlotLimit(int characterId, int kind) {
        try (var store = StorageBagSlotDataService.open()) {
            {
                var matching = store.loadSlotLimitSelectStorageBagSlot(characterId, kind);
                StoreRow rs = StoreRow.first(matching);
                if (rs == null) return DEFAULT_SLOT_LIMIT;
                int limit = rs.getInt("slotLimit");
                if (limit <= 0 || limit > Short.MAX_VALUE || matching.size() > 1) {
                    throw new IllegalStateException(I18nUtil.getExceptionMessage("StorageBagSlotDAO.invalidLimit", characterId, kind));
                }
                return limit;
            }
        } catch (SQLException e) {
            throw new IllegalStateException(I18nUtil.getExceptionMessage("StorageBagSlotDAO.invalidLimit", characterId, kind), e);
        }
    }

    /**
     * 写入（UPSERT）指定角色 + 标签的独立槽位上限。
     *
     * @return 写库成功 true；表缺失 / 异常时 WARN 并返回 false（调用方据此决定回滚点券）
     */
    public static boolean saveSlotLimit(int characterId, int kind, int slotLimit) {
        try (var store = StorageBagSlotDataService.open()) {
            int affected = store.saveSlotLimitInsertStorageBagSlot(characterId, kind, slotLimit);
            if (affected > 0) {
                log.info("[StorageBag] slot limit persisted char={} kind={} slotLimit={}",
                        characterId, kind, slotLimit);
                return true;
            }
            log.warn(I18nUtil.getLogMessage("StorageBagSlotDAO.writeFailed", characterId, kind, slotLimit));
            return false;
        } catch (SQLException e) {
            log.warn(I18nUtil.getLogMessage("StorageBagSlotDAO.writeFailed", characterId, kind, slotLimit), e);
            return false;
        }
    }
}
