package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface BuddylistModifyDataMapper {
    List<StoreRow> getCharacterIdAndNameFromDatabaseSelectCharacters(@Param("name") String name);
    List<StoreRow> handlePacketSelectBuddies(@Param("characterid") int characterid);
    List<StoreRow> handlePacketSelectBuddies2(@Param("characterid") int characterid, @Param("buddyid") int buddyid);
    int handlePacketInsertBuddies(@Param("characterid") int characterid, @Param("buddyid") int buddyid, @Param("group") String group);
    List<StoreRow> handlePacketSelectCharacters(@Param("id") int id);
    int handlePacketDeleteBuddies(@Param("characterid") int characterid, @Param("buddyid") int buddyid);
    int handlePacketInsertBuddies2(@Param("characterid") int characterid, @Param("buddyid") int buddyid, @Param("group") String group);
    int handlePacketUpdateBuddies(@Param("characterid") int characterid, @Param("buddyid") int buddyid);
}
