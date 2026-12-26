package org.gms.dao.mapper;

import com.mybatisflex.core.BaseMapper;
import com.mybatisflex.core.query.QueryWrapper;
import org.gms.dao.entity.CharacterElementStateDO;

import static org.gms.dao.entity.table.CharacterElementStateDOTableDef.CHARACTER_ELEMENT_STATE_D_O;

/** 角色元素状态表 映射层。 */
public interface CharacterElementStateMapper extends BaseMapper<CharacterElementStateDO> {

    /** 显式 upsert：避免 @Id(KeyType.None) 下 BaseMapper.insertOrUpdate 误判主键导致静默不落库。 */
    default int upsertState(int characterId, byte activeElement, byte unlockedMask) {
        CharacterElementStateDO row = selectOneByQuery(
                QueryWrapper.create().where(CHARACTER_ELEMENT_STATE_D_O.CHARACTER_ID.eq(characterId)));
        if (row == null) {
            return insertSelective(CharacterElementStateDO.builder()
                    .characterId(characterId)
                    .activeElement(activeElement)
                    .unlockedMask(unlockedMask)
                    .build());
        }
        row.setActiveElement(activeElement);
        row.setUnlockedMask(unlockedMask);
        return updateByQuery(row, QueryWrapper.create()
                .where(CHARACTER_ELEMENT_STATE_D_O.CHARACTER_ID.eq(characterId)));
    }
}