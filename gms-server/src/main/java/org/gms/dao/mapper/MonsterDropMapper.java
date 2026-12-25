package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.server.life.MonsterDropEntry;
import org.gms.server.life.MonsterGlobalDropEntry;

import java.util.List;

@Mapper
public interface MonsterDropMapper {
    List<MonsterDropEntry> byMonster(@Param("id") int id);
    List<MonsterGlobalDropEntry> global();
}
