package org.gms.dao.mapper.persistence;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface CharacterDataMapper {
    int deleteCharacterByIdDeleteCharacterexplogs(@Param("charid") int charid);
}
