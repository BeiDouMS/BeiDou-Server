package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Param;
import org.gms.dao.entity.ItemStoreRow;

import java.util.List;

/** 物品、装备属性、雇佣商店捆数均使用同一连接。 */
public interface ItemStoreMapper {
    Long containerVersion(@Param("storeType") int storeType, @Param("ownerId") int ownerId);

    int initializeVersion(@Param("storeType") int storeType, @Param("account") boolean account,
                          @Param("ownerId") int ownerId);

    int advanceVersion(@Param("storeType") int storeType, @Param("ownerId") int ownerId,
                       @Param("expected") long expected);

    int invalidateVersion(@Param("storeType") int storeType, @Param("ownerId") int ownerId);

    List<ItemStoreRow> load(@Param("storeType") int storeType, @Param("account") boolean account,
                            @Param("ownerId") int ownerId, @Param("inventoryType") Integer inventoryType,
                            @Param("merchant") boolean merchant);

    List<ItemStoreRow> lockSnapshot(@Param("storeType") int storeType, @Param("account") boolean account,
                            @Param("ownerId") int ownerId, @Param("inventoryType") Integer inventoryType,
                            @Param("merchant") boolean merchant);

    List<ItemStoreRow> loadEquipped(@Param("account") boolean account, @Param("ownerId") int ownerId,
                                    @Param("inventoryType") Integer inventoryType);

    int deleteMerchant(@Param("ownerId") int ownerId);

    int deleteItems(@Param("storeType") int storeType, @Param("account") boolean account, @Param("ownerId") int ownerId);

    int insertItems(@Param("storeType") int storeType, @Param("characterId") Integer characterId,
                    @Param("accountId") Integer accountId, @Param("rows") List<ItemStoreRow> rows);

    int restoreItems(@Param("storeType") int storeType, @Param("characterId") Integer characterId,
                     @Param("accountId") Integer accountId, @Param("rows") List<ItemStoreRow> rows);

    int claimMissing(@Param("storeType") int storeType, @Param("account") boolean account,
                     @Param("ownerId") int ownerId, @Param("ids") List<Long> ids);

    List<ItemStoreRow> lockInstances(@Param("rows") List<ItemStoreRow> rows);

    int deleteTransferred(@Param("rows") List<ItemStoreRow> rows);

    int insertInstances(@Param("storeType") int storeType, @Param("ownerId") int ownerId,
                        @Param("rows") List<ItemStoreRow> rows);

    int bindInstances(@Param("storeType") int storeType, @Param("ownerId") int ownerId,
                      @Param("rows") List<ItemStoreRow> rows);

    Long lockTargetSlot(@Param("ownerId") int ownerId, @Param("position") int position);

    int insertListing(@Param("market") int market, @Param("listing") long listing,
                      @Param("seller") int seller, @Param("item") ItemStoreRow item);

    int holdListing(@Param("market") int market, @Param("listing") long listing,
                    @Param("seller") int seller, @Param("item") ItemStoreRow item);

    ItemStoreRow findListing(@Param("market") int market, @Param("listing") long listing);

    boolean hasEnchants();

    Long lockOwnedInstance(@Param("characterId") int characterId, @Param("template") int template,
                           @Param("instanceId") long instanceId);

    int moveEnchants(@Param("characterId") int characterId, @Param("rows") List<ItemStoreRow> rows);

    int insertEquipment(@Param("rows") List<ItemStoreRow> rows);

    int insertMerchant(@Param("ownerId") int ownerId, @Param("rows") List<ItemStoreRow> rows);
}
