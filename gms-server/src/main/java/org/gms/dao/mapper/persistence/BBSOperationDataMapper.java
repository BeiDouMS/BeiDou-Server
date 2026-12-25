package org.gms.dao.mapper.persistence;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.gms.dao.model.StoreRow;

@Mapper
public interface BBSOperationDataMapper {
    List<StoreRow> displayThreadSelectBbsThreads(@Param("guildid") int guildid, @Param("localthreadid") int localthreadid);
    List<StoreRow> displayThreadSelectBbsThreads2(@Param("guildid") int guildid, @Param("threadid") int threadid);
    List<StoreRow> listBBSThreadsSelectBbsThreads(@Param("guildid") int guildid);
    List<StoreRow> newBBSReplySelectBbsThreads(@Param("guildid") int guildid, @Param("localthreadid") int localthreadid);
    int newBBSReplyInsertBbsReplies(@Param("threadid") int threadid, @Param("postercid") int postercid, @Param("timestamp") long timestamp, @Param("content") String content);
    int newBBSReplyUpdateBbsThreads(@Param("threadid") int threadid);
    int editBBSThreadUpdateBbsThreads(@Param("name") String name, @Param("timestamp") long timestamp, @Param("icon") int icon, @Param("startpost") String startpost, @Param("guildid") int guildid, @Param("localthreadid") int localthreadid, @Param("postercid") int postercid, @Param("value8") boolean value8);
    List<StoreRow> newBBSThreadSelectBbsThreads(@Param("guildid") int guildid);
    int newBBSThreadInsertBbsThreads(@Param("postercid") int postercid, @Param("name") String name, @Param("timestamp") long timestamp, @Param("icon") int icon, @Param("startpost") String startpost, @Param("guildid") int guildid, @Param("localthreadid") int localthreadid);
    List<StoreRow> deleteBBSThreadSelectBbsThreads(@Param("guildid") int guildid, @Param("localthreadid") int localthreadid);
    int deleteBBSThreadDeleteBbsReplies(@Param("threadid") int threadid);
    int deleteBBSThreadDeleteBbsThreads(@Param("threadid") int threadid);
    List<StoreRow> deleteBBSReplySelectBbsReplies(@Param("replyid") int replyid);
    int deleteBBSReplyDeleteBbsReplies(@Param("replyid") int replyid);
    int deleteBBSReplyUpdateBbsThreads(@Param("threadid") int threadid);
    List<StoreRow> displayThreadSelectBbsReplies(@Param("threadid") int threadid);
}
