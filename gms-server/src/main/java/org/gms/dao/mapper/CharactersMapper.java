package org.gms.dao.mapper;

import com.mybatisflex.core.BaseMapper;
import org.gms.dao.entity.CharactersDO;

import java.util.List;

/**
 *  映射层。
 *
 * @author sleep
 * @since 2024-05-24
 */
public interface CharactersMapper extends BaseMapper<CharactersDO> {
    void updateAllHasMerchant(Integer value);

    List<CharactersDO> selectIdAndWorldListByAccountId(int accountId);
}
