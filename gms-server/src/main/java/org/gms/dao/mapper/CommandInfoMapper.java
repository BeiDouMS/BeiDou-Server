package org.gms.dao.mapper;

import com.mybatisflex.core.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.entity.CommandInfoDO;

/**
 * gm指令
 *
 * @author cbwsnr
 * @since 2024-10-01
 */
public interface CommandInfoMapper extends BaseMapper<CommandInfoDO> {
    CommandInfoDO lockCommand(@Param("id") int id);

    // 旧表仅有主键。重名配置无法唯一对应到执行表中的一个指令。
    int countBySyntax(@Param("syntax") String syntax);

    int updateSettings(@Param("id") int id, @Param("level") int level, @Param("enabled") boolean enabled,
                       @Param("previousLevel") int previousLevel, @Param("previousEnabled") boolean previousEnabled);
}
