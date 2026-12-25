package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface RingActionDataMapper {
    int eraseEngagementOfflineUpdateCharacters(@Param("id") int id);
    List<StoreRow> breakEngagementOfflineSelectCharacters(@Param("id") int id);
    int breakEngagementOfflineUpdateInventoryitems(@Param("itemid") int itemid, @Param("characterid") int characterid);
}
