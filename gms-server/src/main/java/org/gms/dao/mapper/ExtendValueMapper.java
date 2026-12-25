package org.gms.dao.mapper;

import com.mybatisflex.core.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.entity.ExtendValueDO;

import java.sql.Date;
import java.util.List;

/**
 * 扩展字段表 映射层。
 *
 * @author CN
 * @since 2024-07-08
 */
public interface ExtendValueMapper extends BaseMapper<ExtendValueDO> {
    void clean(@Param("extendType") String extendType, @Param("createTime") Date createTime);
}
