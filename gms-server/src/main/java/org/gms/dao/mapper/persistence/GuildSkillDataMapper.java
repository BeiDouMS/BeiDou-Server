package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface GuildSkillDataMapper {
    List<StoreRow> loadFromDbSelectGuildskills(@Param("guildid") int guildid);
    int flushToDbDeleteGuildskills(@Param("guildid") int guildid);
    int flushToDbInsertGuildskills(@Param("guildid") int guildid, @Param("skillid") int skillid, @Param("level") byte level, @Param("timestamp") long timestamp, @Param("purchaser") String purchaser, @Param("activator") String activator);
}
