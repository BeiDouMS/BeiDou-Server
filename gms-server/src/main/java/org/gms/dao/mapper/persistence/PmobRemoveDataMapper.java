package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface PmobRemoveDataMapper {
    List<StoreRow> lockSpawns(@Param("world") int world, @Param("map") int map, @Param("type") String type, @Param("life") int life, @Param("x1") int x1, @Param("x2") int x2, @Param("y1") int y1, @Param("y2") int y2);
    int deleteSpawns(@Param("world") int world, @Param("map") int map, @Param("type") String type, @Param("life") int life, @Param("x1") int x1, @Param("x2") int x2, @Param("y1") int y1, @Param("y2") int y2);
}
