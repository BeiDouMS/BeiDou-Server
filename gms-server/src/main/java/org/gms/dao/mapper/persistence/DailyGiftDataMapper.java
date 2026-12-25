package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface DailyGiftDataMapper {
    int saveInsertDailyGiftState(@Param("characterid") int characterid, @Param("giftDay") int giftDay, @Param("giftClaimed") int giftClaimed, @Param("giftLastClaim") long giftLastClaim, @Param("giftMonthKey") int giftMonthKey, @Param("premiumLeft") short premiumLeft);
    List<StoreRow> loadSelectDailyGiftState(@Param("characterid") int characterid);
}
