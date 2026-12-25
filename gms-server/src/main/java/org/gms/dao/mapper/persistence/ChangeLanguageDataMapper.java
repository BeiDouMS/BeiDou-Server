package org.gms.dao.mapper.persistence;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ChangeLanguageDataMapper {
    int persistLanguageUpdateAccounts(@Param("language") int language, @Param("id") int id);
}
