package org.gms.dao.mapper;

import com.mybatisflex.core.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.entity.SideMenuDO;

public interface SideMenuMapper extends BaseMapper<SideMenuDO> {
    SideMenuDO currentMenu();

    // 空表的两个首发请求必须争用同一个主键，不能各自插入自增行。
    int initialize(@Param("next") long next, @Param("json") String json, @Param("remark") String remark);

    int replaceMenu(@Param("id") long id, @Param("expected") long expected, @Param("next") long next,
                    @Param("json") String json, @Param("remark") String remark);
}
