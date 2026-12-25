package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.BBSOperationDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class BBSOperationDataService extends MapperService<BBSOperationDataMapper> {
    @Autowired
    public BBSOperationDataService(BBSOperationDataMapper mapper) {
        super(BBSOperationDataMapper.class, mapper);
    }

    private BBSOperationDataService(Connection connection, boolean owned) {
        super(BBSOperationDataMapper.class, connection, owned);
    }

    public static BBSOperationDataService open() throws SQLException {
        return new BBSOperationDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> displayThreadSelectBbsThreads(int guildid, int localthreadid) throws SQLException {
        return mapped(m -> m.displayThreadSelectBbsThreads(guildid, localthreadid));
    }

    public List<StoreRow> displayThreadSelectBbsThreads2(int guildid, int threadid) throws SQLException {
        return mapped(m -> m.displayThreadSelectBbsThreads2(guildid, threadid));
    }

    public List<StoreRow> listBBSThreadsSelectBbsThreads(int guildid) throws SQLException {
        return mapped(m -> m.listBBSThreadsSelectBbsThreads(guildid));
    }

    public List<StoreRow> newBBSReplySelectBbsThreads(int guildid, int localthreadid) throws SQLException {
        return mapped(m -> m.newBBSReplySelectBbsThreads(guildid, localthreadid));
    }

    public int newBBSReplyInsertBbsReplies(int threadid, int postercid, long timestamp, String content) throws SQLException {
        return mapped(m -> m.newBBSReplyInsertBbsReplies(threadid, postercid, timestamp, content));
    }

    public int newBBSReplyUpdateBbsThreads(int threadid) throws SQLException {
        return mapped(m -> m.newBBSReplyUpdateBbsThreads(threadid));
    }

    public int editBBSThreadUpdateBbsThreads(String name, long timestamp, int icon, String startpost, int guildid, int localthreadid, int postercid, boolean value8) throws SQLException {
        return mapped(m -> m.editBBSThreadUpdateBbsThreads(name, timestamp, icon, startpost, guildid, localthreadid, postercid, value8));
    }

    public List<StoreRow> newBBSThreadSelectBbsThreads(int guildid) throws SQLException {
        return mapped(m -> m.newBBSThreadSelectBbsThreads(guildid));
    }

    public int newBBSThreadInsertBbsThreads(int postercid, String name, long timestamp, int icon, String startpost, int guildid, int localthreadid) throws SQLException {
        return mapped(m -> m.newBBSThreadInsertBbsThreads(postercid, name, timestamp, icon, startpost, guildid, localthreadid));
    }

    public List<StoreRow> deleteBBSThreadSelectBbsThreads(int guildid, int localthreadid) throws SQLException {
        return mapped(m -> m.deleteBBSThreadSelectBbsThreads(guildid, localthreadid));
    }

    public int deleteBBSThreadDeleteBbsReplies(int threadid) throws SQLException {
        return mapped(m -> m.deleteBBSThreadDeleteBbsReplies(threadid));
    }

    public int deleteBBSThreadDeleteBbsThreads(int threadid) throws SQLException {
        return mapped(m -> m.deleteBBSThreadDeleteBbsThreads(threadid));
    }

    public List<StoreRow> deleteBBSReplySelectBbsReplies(int replyid) throws SQLException {
        return mapped(m -> m.deleteBBSReplySelectBbsReplies(replyid));
    }

    public int deleteBBSReplyDeleteBbsReplies(int replyid) throws SQLException {
        return mapped(m -> m.deleteBBSReplyDeleteBbsReplies(replyid));
    }

    public int deleteBBSReplyUpdateBbsThreads(int threadid) throws SQLException {
        return mapped(m -> m.deleteBBSReplyUpdateBbsThreads(threadid));
    }

    public List<StoreRow> displayThreadSelectBbsReplies(int threadid) throws SQLException {
        return mapped(m -> m.displayThreadSelectBbsReplies(threadid));
    }
}
