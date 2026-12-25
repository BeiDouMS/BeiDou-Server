package org.gms.dao.mapper.persistence;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface FamilyDataMapper {
    int setMessageUpdateFamilyCharacter(@Param("precepts") String precepts, @Param("cid") int cid);
}
