package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Param;

/** 每条读写都限定操作者。仅在占位和核对的短事务中锁定已有授权行。 */
public interface PlayerGrantMapper {
    record Row(String requestId, String previous, String payload, String state) {}

    Integer lockOwner(@Param("admin") int admin);

    Row latest(@Param("admin") int admin);

    Row find(@Param("admin") int admin, @Param("requestId") String requestId);

    int reserve(@Param("admin") int admin, @Param("requestId") String requestId,
                @Param("previous") String previous, @Param("payload") String payload);

    int finish(@Param("admin") int admin, @Param("requestId") String requestId,
               @Param("state") String state, @Param("failureClass") String failureClass);

    int check(@Param("admin") int admin, @Param("requestId") String requestId);
}
