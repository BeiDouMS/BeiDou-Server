package org.gms.dao.mapper.persistence;

import java.sql.Timestamp;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface ExpeditionBossQueryDataMapper {
    List<StoreRow> queryStats(@Param("byBoss") boolean byBoss, @Param("from") Timestamp from, @Param("to") Timestamp to);
    List<StoreRow> queryOps(@Param("operator") String operator, @Param("expeditionType") String expeditionType, @Param("from") Timestamp from, @Param("to") Timestamp to, @Param("offset") int offset, @Param("limit") int limit);
    List<StoreRow> queryEvents(@Param("expeditionType") String expeditionType, @Param("characterId") Integer characterId, @Param("characterName") String characterName, @Param("eventType") String eventType, @Param("from") Timestamp from, @Param("to") Timestamp to, @Param("offset") int offset, @Param("limit") int limit);
    List<StoreRow> queryKills(@Param("worldId") Integer worldId, @Param("channelId") Integer channelId, @Param("expeditionType") String expeditionType, @Param("bossName") String bossName, @Param("leaderCid") Integer leaderCid, @Param("leaderName") String leaderName, @Param("killerCid") Integer killerCid, @Param("killerName") String killerName, @Param("mvpCid") Integer mvpCid, @Param("from") Timestamp from, @Param("to") Timestamp to, @Param("offset") int offset, @Param("limit") int limit);
    List<StoreRow> queryUsage(@Param("worldId") Integer worldId, @Param("bossType") String bossType, @Param("cid") Integer cid, @Param("name") String name, @Param("weekly") Boolean weekly, @Param("offset") int offset, @Param("limit") int limit, @Param("cutoff") Timestamp cutoff);
}
