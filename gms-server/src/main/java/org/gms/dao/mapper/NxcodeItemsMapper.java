package org.gms.dao.mapper;

import com.mybatisflex.core.BaseMapper;
import org.gms.dao.entity.NxcodeItemsDO;

/**
 *  映射层。
 *
 * @author sleep
 * @since 2024-05-24
 */
public interface NxcodeItemsMapper extends BaseMapper<NxcodeItemsDO> {
    void clearExpirations(long timeClear);
}
