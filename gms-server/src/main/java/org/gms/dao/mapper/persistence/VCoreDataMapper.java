package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface VCoreDataMapper {
    List<StoreRow> loadCoresSelectVcores(@Param("characterid") int characterid);
    List<StoreRow> loadFragmentsSelectVcorefragments(@Param("characterid") int characterid);
    List<StoreRow> loadSlotExtendSelectVmatrixslots(@Param("characterid") int characterid);
    int saveCoresDeleteVcores(@Param("characterid") int characterid);
    int saveCoresInsertVcores(@Param("characterid") int characterid, @Param("vcoreid") int vcoreid, @Param("skill1") int skill1, @Param("skill2") int skill2, @Param("skill3") int skill3, @Param("level") int level, @Param("exp") int exp, @Param("dateexpire") long dateexpire, @Param("slot") int slot, @Param("idx") int idx, @Param("lock") int lock);
    int saveFragmentsInsertVcorefragments(@Param("characterid") int characterid, @Param("fragments") int fragments);
    int saveSlotExtendDeleteVmatrixslots(@Param("characterid") int characterid);
    int saveSlotExtendInsertVmatrixslots(@Param("characterid") int characterid, @Param("slot") int slot, @Param("extend") int extend);
    List<StoreRow> loadAllSelectVmatrixslots(@Param("characterid") int characterid);
    int saveAllInsertVmatrixslots(@Param("characterid") int characterid, @Param("index") int index, @Param("index3") int index3);
}
