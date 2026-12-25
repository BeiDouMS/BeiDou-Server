package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** PQ 配置与访问审计，所有业务输入都以绑定参数传入。 */
public interface PartyQuestMapper {
    record ChainConfig(String chainKey, int dailyLimit, boolean enabled, String remark) {}
    record Member(int id, String name) {}
    record Run(String id, String key, int world, int channel) {}

    ChainConfig lockConfig(@Param("key") String key);

    LocalDateTime currentTime();

    // 同一入场批次的统计和落库使用同一个数据库时刻，跨午夜不会借用前一天的名额。
    Integer limitedMember(@Param("run") Run run, @Param("members") List<Member> members,
                          @Param("limit") int limit, @Param("at") LocalDateTime at);

    void recordBatch(@Param("run") Run run, @Param("members") List<Member> members,
                     @Param("event") String event, @Param("duration") long duration, @Param("at") LocalDateTime at);

    List<ChainConfig> configs(@Param("keys") List<String> keys);

    // 仅新建时接收备注，后续开关/次数修改不可覆盖其他人保存的备注。
    int save(@Param("key") String key, @Param("name") String name, @Param("limit") int limit,
             @Param("enabled") boolean enabled, @Param("remark") String remark);

    int logConfig(@Param("operator") String operator, @Param("key") String key, @Param("detail") String detail);

    int addVisit(@Param("world") int world, @Param("channel") int channel, @Param("key") String key,
                 @Param("cid") int cid, @Param("name") String name, @Param("event") String event,
                 @Param("duration") long duration, @Param("detail") String detail);

    List<Map<String, Object>> visits(@Param("key") String key, @Param("cid") Integer cid,
                                     @Param("name") String name, @Param("event") String event,
                                     @Param("from") String from, @Param("to") String to,
                                     @Param("offset") int offset, @Param("limit") int limit);
}
