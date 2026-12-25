package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;

/** 在线角色的两项余额来自已加锁的角色快照，只供月卡日领使用。 */
public interface CommerceDailyMapper {
    int legacyClaim(@Param("cid") int cid, @Param("day") LocalDate day);

    int saveCredit(@Param("owner") int owner, @Param("credit") int credit);

    int saveMesos(@Param("owner") int owner, @Param("cid") int cid, @Param("mesos") long mesos);
}
