package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** PQ 配置与访问审计，所有业务输入都以绑定参数传入。 */
public interface PartyQuestMapper {
    record ChainConfig(String chainKey, int dailyLimit, boolean enabled, String remark) {}
    record Member(int id, String name) {}
    record Run(String id, String key, int world, int channel) {}

    @Select("""
            SELECT chain_key AS chainKey, daily_limit AS dailyLimit, enabled, COALESCE(remark,'') AS remark
            FROM pq_chain WHERE chain_key=#{key} FOR UPDATE
            """)
    ChainConfig lockConfig(@Param("key") String key);

    @Select("SELECT CURRENT_TIMESTAMP")
    LocalDateTime currentTime();

    // 同一入场批次的统计和落库使用同一个数据库时刻，跨午夜不会借用前一天的名额。
    @Select("""
            <script>
            SELECT character_id FROM pq_visit_log
             WHERE pq_type=#{run.key} AND event_type='ENTER'
               AND character_id IN
               <foreach collection="members" item="member" open="(" separator="," close=")">#{member.id}</foreach>
               AND event_at &gt;= DATE(#{at}) AND event_at &lt; DATE(#{at}) + INTERVAL 1 DAY
               AND (run_id IS NULL OR run_id &lt;&gt; #{run.id})
             GROUP BY character_id HAVING COUNT(*) &gt;= #{limit}
             ORDER BY character_id LIMIT 1
            </script>
            """)
    Integer limitedMember(@Param("run") Run run, @Param("members") List<Member> members,
                          @Param("limit") int limit, @Param("at") LocalDateTime at);

    @Insert("""
            <script>
            INSERT INTO pq_visit_log (run_id, world_id, channel_id, pq_type, character_id, character_name,
                                      event_type, duration_ms, detail, event_at)
            VALUES
            <foreach collection="members" item="member" separator=",">
                (#{run.id},#{run.world},#{run.channel},#{run.key},#{member.id},#{member.name},
                 #{event},#{duration},'',#{at})
            </foreach>
            ON DUPLICATE KEY UPDATE id=id
            </script>
            """)
    void recordBatch(@Param("run") Run run, @Param("members") List<Member> members,
                     @Param("event") String event, @Param("duration") long duration, @Param("at") LocalDateTime at);

    @Select("""
            <script>
            SELECT chain_key AS chainKey, daily_limit AS dailyLimit, enabled, COALESCE(remark,'') AS remark
              FROM pq_chain WHERE chain_key IN
              <foreach collection="keys" item="key" open="(" separator="," close=")">#{key}</foreach>
            </script>
            """)
    List<ChainConfig> configs(@Param("keys") List<String> keys);

    // 仅新建时接收备注，后续开关/次数修改不可覆盖其他人保存的备注。
    @Insert("""
            INSERT INTO pq_chain (chain_key,name_zh,daily_limit,enabled,remark)
            VALUES (#{key},#{name},#{limit},#{enabled},#{remark})
            ON DUPLICATE KEY UPDATE daily_limit=#{limit},enabled=#{enabled}
            """)
    int save(@Param("key") String key, @Param("name") String name, @Param("limit") int limit,
             @Param("enabled") boolean enabled, @Param("remark") String remark);

    @Insert("""
            INSERT INTO expedition_boss_op_log (operator,op_type,expedition_type,target_cid,detail,op_at)
            VALUES (#{operator},'PQ_SET_CHAIN_CONFIG',#{key},NULL,#{detail},CURRENT_TIMESTAMP)
            """)
    int logConfig(@Param("operator") String operator, @Param("key") String key, @Param("detail") String detail);

    @Insert("""
            INSERT INTO pq_visit_log (world_id,channel_id,pq_type,character_id,character_name,
                                      event_type,duration_ms,detail,event_at)
            VALUES (#{world},#{channel},#{key},#{cid},#{name},#{event},#{duration},#{detail},CURRENT_TIMESTAMP)
            """)
    int addVisit(@Param("world") int world, @Param("channel") int channel, @Param("key") String key,
                 @Param("cid") int cid, @Param("name") String name, @Param("event") String event,
                 @Param("duration") long duration, @Param("detail") String detail);

    @Select("""
            <script>
            SELECT id, world_id AS worldId, channel_id AS channelId, pq_type AS chainKey,
                   character_id AS characterId, character_name AS characterName, event_type AS eventType,
                   duration_ms AS durationMs, detail, event_at AS eventAt
              FROM pq_visit_log
              <where>
                <if test="key != null and key != ''">AND pq_type=#{key}</if>
                <if test="cid != null and cid > 0">AND character_id=#{cid}</if>
                <if test="name != null and name != ''">AND character_name LIKE CONCAT('%',#{name},'%')</if>
                <if test="event != null and event != ''">AND event_type=#{event}</if>
                <if test="from != null and from != ''">AND event_at &gt;= #{from}</if>
                <if test="to != null and to != ''">AND event_at &lt;= #{to}</if>
              </where>
            ORDER BY event_at DESC, id DESC LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    List<Map<String, Object>> visits(@Param("key") String key, @Param("cid") Integer cid,
                                     @Param("name") String name, @Param("event") String event,
                                     @Param("from") String from, @Param("to") String to,
                                     @Param("offset") int offset, @Param("limit") int limit);
}
