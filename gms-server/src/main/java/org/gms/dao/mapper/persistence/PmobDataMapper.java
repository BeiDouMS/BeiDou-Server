package org.gms.dao.mapper.persistence;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface PmobDataMapper {
    int executeInsertPlife(@Param("life") int life, @Param("f") int f, @Param("fh") int fh, @Param("cy") int cy, @Param("rx0") int rx0, @Param("rx1") int rx1, @Param("type") String type, @Param("x") int x, @Param("y") int y, @Param("world") int world, @Param("map") int map, @Param("mobtime") int mobtime, @Param("hide") int hide);
}
