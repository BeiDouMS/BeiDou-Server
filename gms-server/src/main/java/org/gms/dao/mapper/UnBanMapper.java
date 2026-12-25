package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface UnBanMapper {
    Integer lockAccount(@Param("characterName") String characterName);
    int clearBan(@Param("accountId") int accountId);
    int clearIp(@Param("accountId") int accountId);
    int clearMac(@Param("accountId") int accountId);
}
