package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface MonsterBookDataMapper {
    int saveCardsInsertMonsterbook(@Param("charid") int charid, @Param("cardid") int cardid, @Param("level") int level, @Param("level4") int level4);
    List<StoreRow> getCardTierSizeSelectMonstercarddata();
}
