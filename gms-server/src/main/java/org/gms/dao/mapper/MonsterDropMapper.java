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

    record Range(int low, int high) {}
    record Source(int monsterId, int chance, int questId) {}
    List<Integer> itemIds(@Param("ranges") List<Range> ranges);
    List<Source> sources(@Param("itemId") int itemId);
}
