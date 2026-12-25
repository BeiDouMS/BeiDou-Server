package org.gms.dao.mapper.persistence;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ExpeditionBossDataMapper {
    int resetUsage(@Param("cid") int cid, @Param("type") String type, @Param("weekly") boolean weekly);
}
