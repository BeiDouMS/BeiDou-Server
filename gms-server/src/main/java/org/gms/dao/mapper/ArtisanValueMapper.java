package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Param;

/** 沿用 extend_value 复合主键。回执只能插入，重复插入使整个领取事务回滚。 */
public interface ArtisanValueMapper {
    String get(@Param("id") String id,@Param("type") String type,@Param("name") String name);

    int receipt(@Param("id") String id,@Param("type") String type,@Param("name") String name,
                @Param("value") String value);

    int save(@Param("id") String id,@Param("type") String type,@Param("name") String name,
             @Param("value") String value);
}
