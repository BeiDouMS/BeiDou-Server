package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.GeneratedId;
import org.gms.dao.model.StoreRow;

@Mapper
public interface WorldDataMapper {
    List<StoreRow> getRelationshipCoupleFromDbSelectMarriages(@Param("marriageid") int marriageid);
    List<StoreRow> getRelationshipCoupleFromDbSelectMarriages2(@Param("husbandid") int husbandid, @Param("wifeid") int wifeid);
    int setOfflineGuildStatusUpdateCharacters(@Param("guildid") int guildid, @Param("guildrank") int guildrank, @Param("id") int id);
    int addRelationshipToDbInsertMarriages(@Param("husbandid") int husbandid, @Param("wifeid") int wifeid, @Param("generated") GeneratedId generated);
    int deleteRelationshipFromDbDeleteMarriages(@Param("marriageid") int marriageid);
}
