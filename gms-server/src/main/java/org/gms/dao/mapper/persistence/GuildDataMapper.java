package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface GuildDataMapper {
    List<StoreRow> findById(@Param("guildid") int guildid);
    List<StoreRow> members(@Param("guildid") int guildid);
    int updateGuild(@Param("gP") int gP, @Param("logo") int logo, @Param("logoColor") int logoColor, @Param("logoBG") int logoBG, @Param("logoBGColor") int logoBGColor, @Param("rank1title") String rank1title, @Param("rank2title") String rank2title, @Param("rank3title") String rank3title, @Param("rank4title") String rank4title, @Param("rank5title") String rank5title, @Param("capacity") int capacity, @Param("notice") String notice, @Param("guildid") int guildid);
    List<StoreRow> lockGuild(@Param("guildid") int guildid);
    int detachMembers(@Param("guildid") int guildid);
    int deleteDisbanded(@Param("guildid") int guildid);
    List<StoreRow> findByName(@Param("name") String name);
    int create(@Param("leader") int leader, @Param("name") String name, @Param("signature") int signature);
    List<StoreRow> findByLeader(@Param("leader") int leader);
    int attachLeader(@Param("guildid") int guildid, @Param("id") int id);
    List<StoreRow> topGuilds();
    int setAlliance(@Param("allianceId") int allianceId, @Param("guildid") int guildid);
}
