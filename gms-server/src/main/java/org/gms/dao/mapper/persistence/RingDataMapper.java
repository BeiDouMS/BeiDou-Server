package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface RingDataMapper {
    List<StoreRow> loadFromDbSelectRings(@Param("id") int id);
    int removeRingDeleteRings(@Param("id") int id);
    int removeRingUpdateInventoryequipment(@Param("ringid") int ringid);
    int createRingInsertRings(@Param("id") int id, @Param("itemid") int itemid, @Param("partnerRingId") int partnerRingId, @Param("partnerChrId") int partnerChrId, @Param("partnername") String partnername);
}
