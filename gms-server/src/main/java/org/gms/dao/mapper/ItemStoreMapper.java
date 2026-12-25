package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Param;
import org.gms.dao.entity.ItemStoreRow;

import java.util.List;

/** 物品、装备属性、雇佣商店捆数均使用同一连接。 */
public interface ItemStoreMapper {
    List<ItemStoreRow> load(@Param("storeType") int storeType, @Param("account") boolean account,
                            @Param("ownerId") int ownerId, @Param("inventoryType") Integer inventoryType,
                            @Param("merchant") boolean merchant);

    List<ItemStoreRow> loadEquipped(@Param("account") boolean account, @Param("ownerId") int ownerId,
                                    @Param("inventoryType") Integer inventoryType);

    int deleteMerchant(@Param("ownerId") int ownerId);

    int deleteItems(@Param("storeType") int storeType, @Param("account") boolean account, @Param("ownerId") int ownerId);

    int insertItems(@Param("storeType") int storeType, @Param("characterId") Integer characterId,
                    @Param("accountId") Integer accountId, @Param("rows") List<ItemStoreRow> rows);

    int insertEquipment(@Param("rows") List<ItemStoreRow> rows);

    int insertMerchant(@Param("ownerId") int ownerId, @Param("rows") List<ItemStoreRow> rows);
}
