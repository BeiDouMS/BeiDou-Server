package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface PlayerNPCDataMapper {
    List<StoreRow> removePlayerNPCInternalSelectPlayernpcs(@Param("name") String name, @Param("mapId") Integer mapId);
    int updatePlayerNPCPositionUpdatePlayernpcs(@Param("x") int x, @Param("cy") int cy, @Param("fh") int fh, @Param("rx0") int rx0, @Param("rx1") int rx1, @Param("id") int id);
    List<StoreRow> fetchAvailableScriptIdsFromDbSelectPlayernpcs(@Param("scriptid") int scriptid, @Param("scriptid2") int scriptid2);
    int removePlayerNPCInternalDeletePlayernpcs(@Param("id") int id);
    int removePlayerNPCInternalDeletePlayernpcsEquip(@Param("npcid") int npcid);
    List<StoreRow> removeAllPlayerNPCSelectPlayernpcs();
    int removeAllPlayerNPCDeletePlayernpcs();
    int removeAllPlayerNPCDeletePlayernpcsEquip();
    int removeAllPlayerNPCDeletePlayernpcsField();
}
