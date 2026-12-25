package org.gms.service;

import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.ItemFactory;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.entity.ItemStoreRow;
import org.gms.dao.mapper.ItemStoreMapper;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public final class ItemStoreService {
    // 每批装备有数千个参数，限制动态 SQL 长度和单次映射开销。
    private static final int BATCH_SIZE = 64;

    private ItemStoreService() {}

    /** 单独保存时自管事务；创角、角色存档、商城和仓库传入的现有事务完全交给调用方。 */
    public static void replace(Connection con, int storeType, boolean account, int ownerId,
                               List<ItemStoreRow> rows) throws SQLException {
        boolean own = con.getAutoCommit();
        if (own) con.setAutoCommit(false);
        try {
            BorrowedMapper.call(con, ItemStoreMapper.class, mapper -> {
                replaceRows(mapper, storeType, account, ownerId, rows);
                return null;
            });
            if (own) con.commit();
        } catch (SQLException | RuntimeException | Error failure) {
            if (own) {
                try {
                    con.rollback();
                    // 回滚失败时禁止切回自动提交，避免意外提交不完整快照。
                    con.setAutoCommit(true);
                } catch (SQLException rollback) {
                    failure.addSuppressed(rollback);
                }
            }
            throw failure;
        }
        if (own) con.setAutoCommit(true);
    }

    static void replaceRows(ItemStoreMapper mapper, int storeType, boolean account, int ownerId,
                            List<ItemStoreRow> rows) {
        boolean merchant = storeType == ItemFactory.MERCHANT.getValue();
        if (merchant) mapper.deleteMerchant(ownerId);
        mapper.deleteItems(storeType, account, ownerId);
        long previous = 0;
        for (int from = 0; from < rows.size(); from += BATCH_SIZE) {
            var batch = rows.subList(from, Math.min(from + BATCH_SIZE, rows.size()));
            for (var row : batch) row.setInventoryItemId(0);
            check(mapper.insertItems(storeType, account ? null : ownerId, account ? ownerId : null, batch), batch.size());

            // 使用驱动按 VALUES 顺序实际返回的键，不按首键推算。缺键或重复键不得写关联行。
            var equipment = new ArrayList<ItemStoreRow>();
            for (var row : batch) {
                long key = row.getInventoryItemId();
                if (key <= previous) throw new IllegalStateException();
                previous = key;
                if (row.getInventoryType() == InventoryType.EQUIP.getType()
                        || row.getInventoryType() == InventoryType.EQUIPPED.getType()) {
                    equipment.add(row);
                }
            }
            if (merchant) check(mapper.insertMerchant(ownerId, batch), batch.size());
            if (!equipment.isEmpty()) check(mapper.insertEquipment(equipment), equipment.size());
        }
    }

    private static void check(int actual, int expected) {
        if (actual != expected) throw new IllegalStateException();
    }
}
