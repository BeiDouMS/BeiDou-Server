package org.gms.dao.mapper.persistence;

import java.sql.Timestamp;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ExpLoggerDataMapper {
    int psInsertCharacterexplogs(@Param("worldExpRate") float worldExpRate, @Param("expCoupon") int expCoupon, @Param("gainedExp") long gainedExp, @Param("currentExp") long currentExp, @Param("expGainTime") Timestamp expGainTime, @Param("charid") int charid);
}
