package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** 每条读写都限定操作者。仅在占位和核对的短事务中锁定已有授权行。 */
public interface PlayerGrantMapper {
    record Row(String requestId, String previous, String payload, String state) {}

    @Select("""
            SELECT account_id FROM bd_admin_assignment
             WHERE account_id=#{admin} AND role_key='root' FOR UPDATE
            """)
    Integer lockOwner(@Param("admin") int admin);

    @Select("""
            SELECT request_id AS requestId, previous, payload, state FROM bd_player_grant
             WHERE admin_id=#{admin} ORDER BY id DESC LIMIT 1
            """)
    Row latest(@Param("admin") int admin);

    @Select("""
            SELECT request_id AS requestId, previous, payload, state FROM bd_player_grant
             WHERE admin_id=#{admin} AND request_id=#{requestId}
            """)
    Row find(@Param("admin") int admin, @Param("requestId") String requestId);

    @Insert("""
            INSERT INTO bd_player_grant (admin_id, request_id, previous, payload, state)
            VALUES (#{admin}, #{requestId}, #{previous}, #{payload}, 'PROCESSING')
            """)
    int reserve(@Param("admin") int admin, @Param("requestId") String requestId,
                @Param("previous") String previous, @Param("payload") String payload);

    @Update("""
            UPDATE bd_player_grant SET state=#{state}, failure_class=#{failureClass}, settled_at=CURRENT_TIMESTAMP(3)
             WHERE admin_id=#{admin} AND request_id=#{requestId} AND state='PROCESSING'
            """)
    int finish(@Param("admin") int admin, @Param("requestId") String requestId,
               @Param("state") String state, @Param("failureClass") String failureClass);

    @Update("""
            UPDATE bd_player_grant SET state='CHECKED', checked_at=CURRENT_TIMESTAMP(3)
             WHERE admin_id=#{admin} AND request_id=#{requestId} AND state='UNKNOWN'
            """)
    int check(@Param("admin") int admin, @Param("requestId") String requestId);
}
