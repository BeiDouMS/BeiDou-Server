package org.gms.dao.mapper.persistence;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ExpeditionEventDataMapper {
    int logEventInsertExpeditionBossEventLog(@Param("value1") int value1, @Param("value2") int value2, @Param("value3") String value3, @Param("value4") int value4, @Param("value5") String value5, @Param("value6") String value6, @Param("value7") String value7);
    int logOpInsertExpeditionBossOpLog(@Param("value1") String value1, @Param("value2") String value2, @Param("value3") String value3, @Param("value4") Object value4, @Param("value5") String value5);
}
