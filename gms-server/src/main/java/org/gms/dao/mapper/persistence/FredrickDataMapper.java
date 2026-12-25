package org.gms.dao.mapper.persistence;

import java.sql.Timestamp;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface FredrickDataMapper {
    List<StoreRow> netMesoSelectFredstorage(@Param("cid") int cid, @Param("lock") boolean lock);
    List<StoreRow> manifestSelectInventoryitems(@Param("itemType") int itemType, @Param("cid") int cid, @Param("lock") boolean lock);
    int removeFredrickLogDeleteFredstorage(@Param("cid") int cid);
    int insertFredrickLogInsertFredstorage(@Param("cid") int cid, @Param("timestamp") Timestamp timestamp);
    int removeFredrickRemindersDeleteNotes(@Param("fieldFrom") String fieldFrom, @Param("to") String to);
    List<StoreRow> runFredrickScheduleSelectFredstorage();
    int runFredrickScheduleDeleteInventoryitems(@Param("type") int type, @Param("characterid") int characterid);
    int runFredrickScheduleUpdateCharacters(@Param("id") int id);
    int runFredrickScheduleUpdateFredstorage(@Param("daynotes") int daynotes, @Param("cid") int cid);
    List<StoreRow> writeSelectCharacters(@Param("id") int id);
    int writeDeleteInventoryitems(@Param("type") int type, @Param("characterid") int characterid);
    int writeUpdateCharacters(@Param("meso") long meso, @Param("id") int id);
}
