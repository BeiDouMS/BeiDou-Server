package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface DailyCheckinDataMapper {
    int saveInsertCheckinState(@Param("characterid") int characterid, @Param("checkinDay") int checkinDay, @Param("checkinClaimed") int checkinClaimed, @Param("checkinLastClaim") long checkinLastClaim);
    List<StoreRow> loadSelectCheckinState(@Param("characterid") int characterid);
}
