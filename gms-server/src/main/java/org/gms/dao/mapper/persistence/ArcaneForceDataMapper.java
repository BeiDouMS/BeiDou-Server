package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface ArcaneForceDataMapper {
    List<StoreRow> loadFromSelectCharacterForce(@Param("characterid") int characterid);
    int saveInsertCharacterForce(@Param("characterid") int characterid, @Param("arcaneForce") int arcaneForce, @Param("authenticForce") int authenticForce);
    int saveUpdateCharacterForce(@Param("arcaneLevel") int arcaneLevel, @Param("authenticLevel") int authenticLevel, @Param("mysticUnlockMask") int mysticUnlockMask, @Param("mysticProgress") int mysticProgress, @Param("mysticLevelGate") int mysticLevelGate, @Param("characterid") int characterid);
}
