package org.gms.dao.mapper;

import com.mybatisflex.core.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.gms.dao.entity.SideMenuDO;

public interface SideMenuMapper extends BaseMapper<SideMenuDO> {
    @Select("SELECT id, revision, json_text AS jsonText, remark FROM xy_side_menu ORDER BY id LIMIT 1")
    SideMenuDO currentMenu();

    // 空表的两个首发请求必须争用同一个主键，不能各自插入自增行。
    @Insert("INSERT INTO xy_side_menu(id,revision,json_text,remark) VALUES(1,#{next},#{json},#{remark})")
    int initialize(@Param("next") long next, @Param("json") String json, @Param("remark") String remark);

    @Update("""
        UPDATE xy_side_menu SET revision=#{next},json_text=#{json},remark=#{remark},update_time=CURRENT_TIMESTAMP
         WHERE id=#{id} AND revision=#{expected}
        """)
    int replaceMenu(@Param("id") long id, @Param("expected") long expected, @Param("next") long next,
                    @Param("json") String json, @Param("remark") String remark);
}
