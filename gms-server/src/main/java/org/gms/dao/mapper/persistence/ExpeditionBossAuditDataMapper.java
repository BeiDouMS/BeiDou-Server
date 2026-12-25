package org.gms.dao.mapper.persistence;

import java.sql.Timestamp;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ExpeditionBossAuditDataMapper {
    int insertInsertExpeditionBossKillLog(@Param("worldId") int worldId, @Param("channelId") int channelId, @Param("expeditionType") String expeditionType, @Param("bossMobId") int bossMobId, @Param("bossName") String bossName, @Param("leaderCid") Object leaderCid, @Param("leaderName") String leaderName, @Param("startAt") Timestamp startAt, @Param("killAt") Timestamp killAt, @Param("durationMs") long durationMs, @Param("participantCount") int participantCount, @Param("partyMemberCount") int partyMemberCount, @Param("killerCid") Object killerCid, @Param("killerName") String killerName, @Param("mvpCid") Object mvpCid, @Param("mvpName") String mvpName, @Param("mvpDamage") long mvpDamage, @Param("totalDamage") long totalDamage, @Param("damageDetail") String damageDetail);
}
