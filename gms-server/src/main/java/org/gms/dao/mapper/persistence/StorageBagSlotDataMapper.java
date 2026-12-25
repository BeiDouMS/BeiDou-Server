package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface StorageBagSlotDataMapper {
    List<StoreRow> loadSlotLimitSelectStorageBagSlot(@Param("characterid") int characterid, @Param("kind") int kind);
    int saveSlotLimitInsertStorageBagSlot(@Param("characterid") int characterid, @Param("kind") int kind, @Param("slotLimit") int slotLimit);
}
