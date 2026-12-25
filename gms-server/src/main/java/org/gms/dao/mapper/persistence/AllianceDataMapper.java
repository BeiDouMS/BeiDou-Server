package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.GeneratedId;
import org.gms.dao.model.StoreRow;

@Mapper
public interface AllianceDataMapper {
    List<StoreRow> findByName(@Param("name") String name);
    int create(@Param("value1") String value1, @Param("value2") int value2, @Param("name") String name, @Param("generated") GeneratedId generated);
    List<StoreRow> lockFoundingGuilds(@Param("value1") int value1, @Param("value2") int value2);
    int clearFoundingMemberships(@Param("value1") int value1, @Param("value2") int value2);
    int attachFoundingGuilds(@Param("allianceId") int allianceId, @Param("value2") int value2, @Param("value3") int value3);
    int insertFoundingMembers(@Param("allianceid") int allianceid, @Param("guildid") int guildid, @Param("value3") int value3, @Param("value4") int value4);
    int assignFoundingRanks(@Param("value1") int value1, @Param("value2") int value2, @Param("value3") int value3, @Param("value4") int value4);
    List<StoreRow> findById(@Param("id") int id);
    List<StoreRow> guildIds(@Param("allianceid") int allianceid);
    int updateTitles(@Param("value1") boolean value1, @Param("value2") String value2, @Param("value3") boolean value3, @Param("value4") String value4, @Param("value5") boolean value5, @Param("value6") String value6, @Param("value7") boolean value7, @Param("value8") String value8, @Param("value9") boolean value9, @Param("value10") String value10, @Param("id") int id);
    int updateNotice(@Param("notice") String notice, @Param("id") int id);
    List<StoreRow> lockAlliance(@Param("id") int id);
    List<StoreRow> lockLeader(@Param("allianceId") int allianceId);
    int demoteLeader(@Param("id") int id, @Param("guildid") int guildid);
    int promoteLeader(@Param("id") int id, @Param("guildid") int guildid, @Param("allianceId") int allianceId);
    List<StoreRow> exists(@Param("id") int id);
    List<StoreRow> lockCapacity(@Param("id") int id);
    List<StoreRow> countGuilds(@Param("allianceid") int allianceid);
    int attachGuild(@Param("allianceId") int allianceId, @Param("guildid") int guildid, @Param("leader") int leader);
    int clearGuildMembership(@Param("guildid") int guildid);
    int insertMembership(@Param("allianceid") int allianceid, @Param("guildid") int guildid);
    int assignGuildRanks(@Param("id") int id, @Param("guildid") int guildid, @Param("id3") int id3);
    int detachGuild(@Param("guildid") int guildid, @Param("allianceId") int allianceId);
    int deleteMembership(@Param("allianceid") int allianceid, @Param("guildid") int guildid);
    int resetGuildRanks(@Param("guildid") int guildid);
    int resetOtherRanks(@Param("allianceId") int allianceId, @Param("guildid") int guildid);
    int detachAll(@Param("allianceId") int allianceId);
    int deleteMemberships(@Param("allianceid") int allianceid);
    int deleteAlliance(@Param("id") int id);
    int clearGuildMembers(@Param("guildid") int guildid);
    int deleteGuild(@Param("guildid") int guildid);
    int resetAllRanks(@Param("allianceId") int allianceId);
    int increaseCapacity(@Param("capacity") int capacity, @Param("id") int id, @Param("capacity3") int capacity3, @Param("capacity4") int capacity4);
    int updateMeso(@Param("meso") long meso, @Param("id") int id);
    List<StoreRow> findLeaderGuild(@Param("allianceId") int allianceId);
}
