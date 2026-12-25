package org.gms.dao.mapper.persistence;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface BanDataMapper {
    int executeInsertIpbans(@Param("value1") String value1, @Param("value2") String value2);
}
