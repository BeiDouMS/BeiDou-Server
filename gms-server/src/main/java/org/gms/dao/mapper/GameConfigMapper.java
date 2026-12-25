package org.gms.dao.mapper;

import com.mybatisflex.core.BaseMapper;
import org.gms.dao.entity.GameConfigDO;
import org.apache.ibatis.annotations.Param;

/**
 * 游戏参数表 映射层。
 *
 * @author CN
 * @since 2024-10-18
 */
public interface GameConfigMapper extends BaseMapper<GameConfigDO> {
    int importWorldValue(@Param("world") String world, @Param("code") String code, @Param("value") String value);

    int importServerValue(@Param("code") String code, @Param("value") String value);

}
