package org.gms.dao.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 沿用 extend_value 复合主键。回执只能插入，重复插入使整个领取事务回滚。 */
public interface ArtisanValueMapper {
    @Select("SELECT COALESCE(extend_value,'') FROM extend_value WHERE extend_id=#{id} "
            +"AND extend_type=#{type} AND extend_name=#{name}")
    String get(@Param("id") String id,@Param("type") String type,@Param("name") String name);

    String INSERT="INSERT INTO extend_value(extend_id,extend_type,extend_name,extend_value,create_time) "
            +"VALUES(#{id},#{type},#{name},#{value},CURRENT_TIMESTAMP)";

    @Insert(INSERT)
    int receipt(@Param("id") String id,@Param("type") String type,@Param("name") String name,
                @Param("value") String value);

    @Insert(INSERT+" ON DUPLICATE KEY UPDATE extend_value=#{value},update_time=CURRENT_TIMESTAMP")
    int save(@Param("id") String id,@Param("type") String type,@Param("name") String name,
             @Param("value") String value);
}
