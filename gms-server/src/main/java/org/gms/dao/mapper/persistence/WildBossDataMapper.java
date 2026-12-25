package org.gms.dao.mapper.persistence;

import java.sql.Timestamp;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface WildBossDataMapper {
    List<StoreRow> kills(@Param("worldId") Integer worldId, @Param("channelId") Integer channelId, @Param("defKey") String defKey, @Param("killerCid") Integer killerCid, @Param("killerName") String killerName, @Param("partyId") Long partyId, @Param("mvp") Boolean mvp, @Param("from") Timestamp from, @Param("to") Timestamp to, @Param("offset") int offset, @Param("limit") int limit);
    List<StoreRow> participants(@Param("ids") List<Long> ids);
    int upsertStateInsertWildBossState(@Param("value1") int value1, @Param("value2") int value2, @Param("value3") String value3, @Param("value4") String value4, @Param("value5") Object value5, @Param("value6") long value6, @Param("value7") long value7, @Param("value8") Timestamp value8, @Param("value9") Timestamp value9, @Param("value10") Object value10, @Param("value11") String value11);
    int insertKillInsertWildBossKill(@Param("worldId") int worldId, @Param("channelId") int channelId, @Param("defKey") String defKey, @Param("mobId") int mobId, @Param("killerCid") Object killerCid, @Param("killerName") String killerName, @Param("partyId") Object partyId, @Param("participantCid") int participantCid, @Param("participantName") String participantName, @Param("participantDamage") long participantDamage, @Param("isMvp") int isMvp, @Param("killedAt") Timestamp killedAt, @Param("respawnAt") Timestamp respawnAt);
    int insertOpInsertWildBossOpLog(@Param("value1") String value1, @Param("value2") String value2, @Param("value3") Object value3, @Param("value4") Object value4, @Param("value5") String value5, @Param("value6") String value6);
}
