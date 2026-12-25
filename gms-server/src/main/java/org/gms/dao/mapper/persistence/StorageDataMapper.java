package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface StorageDataMapper {
    int createInsertStorages(@Param("accountid") int accountid, @Param("world") int world);
    List<StoreRow> loadOrCreateFromDBSelectStorages(@Param("accountid") int accountid, @Param("world") int world);
    int saveToDBUpdateStorages(@Param("slots") int slots, @Param("meso") long meso, @Param("storageid") int storageid);
}
