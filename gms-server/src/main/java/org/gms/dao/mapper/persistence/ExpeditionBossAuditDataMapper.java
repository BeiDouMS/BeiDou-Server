package org.gms.dao.mapper.persistence;

import java.sql.Timestamp;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface ExpeditionBossAuditDataMapper {
    @Select("SELECT GET_LOCK(#{name}, 1)")
    Integer acquireAuditLock(@Param("name") String name);

    @Select("SELECT RELEASE_LOCK(#{name})")
    Integer releaseAuditLock(@Param("name") String name);

    // 同一场的伤害明细可因 Map 遍历顺序而不同，身份不依赖 JSON 的序列化顺序或玩家昵称。
    @Select("""
            SELECT EXISTS (SELECT 1 FROM expedition_boss_kill_log
                WHERE expedition_type = #{type} AND kill_at = #{killAt}
                AND world_id = #{world} AND channel_id = #{channel} AND boss_mob_id = #{boss}
                AND start_at = #{startAt} AND duration_ms = #{duration}
                AND leader_cid <=> #{leader} AND killer_cid <=> #{killer}
                AND total_damage = #{damage})
            """)
    boolean auditRecorded(@Param("world") int world, @Param("channel") int channel, @Param("type") String type,
                          @Param("boss") int boss, @Param("startAt") Timestamp startAt, @Param("killAt") Timestamp killAt,
                          @Param("duration") long duration, @Param("leader") Integer leader,
                          @Param("killer") Integer killer, @Param("damage") long damage);

    int insertInsertExpeditionBossKillLog(@Param("worldId") int worldId, @Param("channelId") int channelId, @Param("expeditionType") String expeditionType, @Param("bossMobId") int bossMobId, @Param("bossName") String bossName, @Param("leaderCid") Object leaderCid, @Param("leaderName") String leaderName, @Param("startAt") Timestamp startAt, @Param("killAt") Timestamp killAt, @Param("durationMs") long durationMs, @Param("participantCount") int participantCount, @Param("partyMemberCount") int partyMemberCount, @Param("killerCid") Object killerCid, @Param("killerName") String killerName, @Param("mvpCid") Object mvpCid, @Param("mvpName") String mvpName, @Param("mvpDamage") long mvpDamage, @Param("totalDamage") long totalDamage, @Param("damageDetail") String damageDetail);
}
