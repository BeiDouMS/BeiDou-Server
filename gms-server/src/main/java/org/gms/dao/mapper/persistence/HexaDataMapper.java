package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface HexaDataMapper {
    Integer lockCharacter(@Param("charid") int charid);
    List<StoreRow> loadSkillsSelectHexaskills(@Param("charid") int charid);
    List<StoreRow> loadStatsSelectHexastats(@Param("charid") int charid);
    int saveSkillsDeleteHexaskills(@Param("charid") int charid);
    int saveSkillsInsertHexaskills(@Param("charid") int charid, @Param("skillid") int skillid, @Param("slv") int slv, @Param("enabled") int enabled, @Param("disabled") int disabled);
    int saveStatsDeleteHexastats(@Param("charid") int charid);
    int saveStatsInsertHexastats(@Param("charid") int charid, @Param("index") int index, @Param("coreid") int coreid, @Param("stat0") int stat0, @Param("level0") int level0, @Param("stat1") int stat1, @Param("level1") int level1, @Param("stat2") int stat2, @Param("level2") int level2);
}
