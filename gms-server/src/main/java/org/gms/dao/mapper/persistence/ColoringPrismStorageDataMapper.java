package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface ColoringPrismStorageDataMapper {
    int upsertUpdateCharacters(@Param("prefix") String prefix, @Param("shue") int shue, @Param("schroma") int schroma, @Param("sbright") int sbright, @Param("id") int id);
    int upsertInsertSkilltints(@Param("characterid") Object characterid, @Param("skillid") Object skillid, @Param("tinthue") Object tinthue, @Param("tintchroma") Object tintchroma, @Param("tintbright") Object tintbright);
    int upsertUpdateInventoryequipment(@Param("tintfxhue") Object tintfxhue, @Param("tintfxchroma") Object tintfxchroma, @Param("tintfxbright") Object tintfxbright, @Param("characterid") Object characterid, @Param("itemid") Object itemid);
    int upsertUpdateInventoryitems(@Param("efftinthue") Object efftinthue, @Param("efftintchroma") Object efftintchroma, @Param("efftintbright") Object efftintbright, @Param("characterid") Object characterid, @Param("itemid") Object itemid);
    int upsertUpdateInventoryequipment2(@Param("tinthue") Object tinthue, @Param("tintchroma") Object tintchroma, @Param("tintbright") Object tintbright, @Param("characterid") Object characterid, @Param("itemid") Object itemid);
    int deleteUpdateCharacters(@Param("prefix") String prefix, @Param("id") int id);
    int deleteDeleteSkilltints(@Param("characterid") Object characterid, @Param("skillid") Object skillid);
    int deleteDeleteCharacterExtraTints(@Param("characterid") Object characterid, @Param("tintKey") Object tintKey);
    int deleteUpdateInventoryequipment(@Param("characterid") Object characterid, @Param("itemid") Object itemid);
    int deleteUpdateInventoryitems(@Param("characterid") Object characterid, @Param("itemid") Object itemid);
    int deleteUpdateInventoryequipment2(@Param("characterid") Object characterid, @Param("itemid") Object itemid);
    int upsertExtraInsertCharacterExtraTints(@Param("characterid") Object characterid, @Param("tintKey") Object tintKey, @Param("tinthue") Object tinthue, @Param("tintchroma") Object tintchroma, @Param("tintbright") Object tintbright);
    List<StoreRow> loadFromDbSelectCharacters(@Param("id") int id);
    List<StoreRow> loadFromDbSelectInventoryitems(@Param("characterid") int characterid);
    List<StoreRow> loadFromDbSelectInventoryitems2(@Param("characterid") int characterid);
    List<StoreRow> loadFromDbSelectSkilltints(@Param("characterid") int characterid);
    List<StoreRow> loadFromDbSelectCharacterExtraTints(@Param("characterid") int characterid);
    List<StoreRow> readyForDbSelectCharacterExtraTints();
}
