package org.gms.client.inventory;

import org.gms.dao.BorrowedMapper;
import org.gms.dao.entity.ItemStoreRow;
import org.gms.dao.mapper.ItemStoreMapper;
import org.gms.service.ItemStoreService;
import org.gms.service.ItemContainerVersion;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** 拍卖、交易市场记录使用各自的行号。装备身份只落在实例表中，不进入展示包或日志。 */
public enum ItemMarket {
    AUCTION(15), MTS(16);

    private final int code;

    ItemMarket(int code) {
        this.code = code;
    }

    public void hold(Connection connection, long listing, int seller, Item item) throws SQLException {
        if (!(item instanceof Equip) || item.getQuantity() != 1) throw new SQLException("Invalid listed equipment");
        ItemStoreRow row = new ItemStoreRow();
        item.writeEquipmentKey(row);
        boolean relist = this == AUCTION && row.getStoreType() == code;
        if (!relist && row.getStoreType() != 0 && (row.getStoreType() != ItemFactory.INVENTORY.getValue()
                || row.getStoreOwner() != seller)) throw new SQLException("Unexpected listing owner");
        // 在独立副本上生成后继凭据，持有者内存只受现有结算成功回调影响。
        Item offered = item.copyForTransfer();
        ItemFactory.INVENTORY.receive(offered, seller);
        offered.writeEquipmentKey(row);
        row.setAndroidAppearance(((Equip) offered).getAndroidAppearance());
        row.setItemId(item.getItemId());
        row.setInventoryType(InventoryType.EQUIP.getType());
        row.setQuantity(1);
        ItemStoreService.holdListing(connection, code, listing, seller, row);
    }

    public boolean stillHeldBySource(Connection connection, Item source) throws SQLException {
        var row = new ItemStoreRow();
        source.writeEquipmentKey(row);
        List<ItemStoreRow> locked = BorrowedMapper.call(connection, ItemStoreMapper.class,
                mapper -> mapper.lockInstances(List.of(row)));
        if (locked.isEmpty()) return true;
        if (locked.size() != 1 || locked.getFirst().getItemId() != source.getItemId()) {
            throw new SQLException("Ambiguous equipment settlement");
        }
        String claim = locked.getFirst().getClaimKey();
        return row.getClaimKey().equals(claim) || row.getTransferFrom().test(claim);
    }

    public void deliver(Connection connection, long listing, int owner, Item target,
                        ItemContainerVersion version, ItemContainerVersion.Batch versions) throws SQLException {
        if (this != MTS || !(target instanceof Equip)) throw new SQLException("Invalid equipment market");
        // 刚领取就转出时也要更新领取人的版本，不能依赖下一次整包存档补绑。
        ItemStoreRow row = ItemFactory.snapshot(target, InventoryType.EQUIP);
        versions.track(row.getInstanceId(), target.containerLink(), version);
        ItemStoreService.receiveListing(connection, listing, owner, row, version, versions);
    }

    public boolean delivered(Connection connection, int owner, Item item) throws SQLException {
        Long id = BorrowedMapper.call(connection, ItemStoreMapper.class,
                mapper -> mapper.lockOwnedInstance(owner, item.getItemId(), item.getEquipmentInstanceId()));
        return id != null;
    }

    public ItemStoreRow find(Connection connection, long listing, int template) throws SQLException {
        ItemStoreRow row = BorrowedMapper.call(connection, ItemStoreMapper.class,
                mapper -> mapper.findListing(code, listing));
        if (row != null && (row.getItemId() != template || row.getClaimKey() == null || row.getStoreType() != code)) {
            throw new SQLException("Unexpected listed equipment");
        }
        // 旧版本已上架的物品没有历史实例记录，首次领取分配新身份，不按模板猜配。
        return row;
    }

    public void restore(Equip item, ItemStoreRow row) {
        if (row == null) return;
        if (row.getStoreType() != code || row.getItemId() != item.getItemId()) throw new IllegalArgumentException();
        item.restoreEquipmentKey(row);
        item.restoreAndroidAppearance(row.getAndroidAppearance());
    }
}
