package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface BuddyListDataMapper {
    List<StoreRow> loadFromDbSelectBuddies(@Param("characterid") int characterid);
    int loadFromDbDeleteBuddies(@Param("characterid") int characterid);
    int addBuddyRequestDeleteBuddies(@Param("characterid") int characterid, @Param("buddyid") int buddyid);
    int addBuddyRequestInsertBuddies(@Param("characterid") int characterid, @Param("buddyid") int buddyid, @Param("group") String group);
}
