package org.gms.service;

import com.mybatisflex.core.query.QueryWrapper;
import lombok.AllArgsConstructor;
import org.gms.dao.mapper.MtsCartMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static org.gms.dao.entity.table.MtsCartDOTableDef.MTS_CART_D_O;

@Service
@AllArgsConstructor
public class MtsService {
    private final MtsCartMapper mtsCartMapper;

    @Transactional(rollbackFor = Exception.class)
    public void deleteMtsByCharacterId(int cid) {
        QueryWrapper queryWrapper = QueryWrapper.create().where(MTS_CART_D_O.CID.eq(cid));
        // 购物车主键与挂单主键相互独立，删除角色不能清理碰巧同号的他人挂单。
        mtsCartMapper.deleteByQuery(queryWrapper);
    }
}
