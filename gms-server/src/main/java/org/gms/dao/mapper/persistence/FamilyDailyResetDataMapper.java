package org.gms.dao.mapper.persistence;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface FamilyDailyResetDataMapper {
    int resetEntitlementUsageUpdateFamilyCharacter(@Param("lastresettime") long lastresettime);
    int resetEntitlementUsageDeleteFamilyEntitlement(@Param("timestamp") long timestamp);
}
