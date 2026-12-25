package org.gms.dao.mapper;

import com.mybatisflex.core.BaseMapper;
import org.gms.dao.entity.GameConfigDO;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 游戏参数表 映射层。
 *
 * @author CN
 * @since 2024-10-18
 */
public interface GameConfigMapper extends BaseMapper<GameConfigDO> {
    @Update("UPDATE game_config SET config_value = #{value} WHERE config_type = 'world' "
            + "AND config_sub_type = #{world} AND config_code = #{code}")
    int importWorldValue(@Param("world") String world, @Param("code") String code, @Param("value") String value);

    @Update("UPDATE game_config SET config_value = #{value} WHERE config_type = 'server' AND config_code = #{code}")
    int importServerValue(@Param("code") String code, @Param("value") String value);

}
