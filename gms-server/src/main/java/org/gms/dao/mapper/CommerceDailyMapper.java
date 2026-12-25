package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;

/** 在线角色的两项余额来自已加锁的角色快照，只供月卡日领使用。 */
public interface CommerceDailyMapper {
    @Select("""
            SELECT COUNT(*) FROM extend_value
             WHERE extend_id=CAST(#{cid} AS CHAR) AND extend_type=22
               AND extend_name='超级月卡工资' AND extend_value='1'
               AND COALESCE(update_time,create_time) >= #{day}
            """)
    int legacyClaim(@Param("cid") int cid, @Param("day") LocalDate day);

    @Update("""
            UPDATE accounts SET nxCredit=#{credit} WHERE id=#{owner} AND loggedin=2 AND banned=0
            """)
    int saveCredit(@Param("owner") int owner, @Param("credit") int credit);

    @Update("""
            UPDATE characters SET meso=#{mesos} WHERE id=#{cid} AND accountid=#{owner}
            """)
    int saveMesos(@Param("owner") int owner, @Param("cid") int cid, @Param("mesos") long mesos);
}
