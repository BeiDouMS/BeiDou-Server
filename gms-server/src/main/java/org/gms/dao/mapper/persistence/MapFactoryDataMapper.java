package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface MapFactoryDataMapper {
    List<StoreRow> loadLifeFromDbSelectPlife(@Param("map") int map, @Param("world") int world);
}
