package org.gms.dao.mapper;

import com.mybatisflex.core.BaseMapper;
import org.gms.dao.entity.NxcodeDO;

/**
 *  映射层。
 *
 * @author sleep
 * @since 2024-05-24
 */
public interface NxcodeMapper extends BaseMapper<NxcodeDO> {
    void clearExpirations(long timeClear);
}
