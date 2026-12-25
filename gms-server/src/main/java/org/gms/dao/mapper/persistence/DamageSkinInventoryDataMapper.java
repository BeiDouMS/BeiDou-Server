package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface DamageSkinInventoryDataMapper {
    int addSkinInsertXyDamageskinInventory(@Param("characterId") int characterId, @Param("skinId") int skinId);
    List<StoreRow> loadSkinsSelectXyDamageskinInventory(@Param("characterId") int characterId);
}
