package org.gms.dao.mapper.persistence;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface AcceptFamilyDataMapper {
    int insertNewFamilyRecordInsertFamilyCharacter(@Param("cid") int cid, @Param("familyid") int familyid, @Param("seniorid") int seniorid);
    int insertNewFamilyRecordUpdateCharacters(@Param("familyid") int familyid, @Param("id") int id);
}
