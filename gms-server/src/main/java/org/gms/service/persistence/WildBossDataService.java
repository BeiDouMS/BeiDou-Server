package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import org.gms.dao.mapper.persistence.WildBossDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class WildBossDataService extends MapperService<WildBossDataMapper> {
    @Autowired
    public WildBossDataService(WildBossDataMapper mapper) {
        super(WildBossDataMapper.class, mapper);
    }

    private WildBossDataService(Connection connection, boolean owned) {
        super(WildBossDataMapper.class, connection, owned);
    }

    public static WildBossDataService open() throws SQLException {
        return new WildBossDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> kills(Integer worldId, Integer channelId, String defKey, Integer killerCid, String killerName, Long partyId, Boolean mvp, Timestamp from, Timestamp to, int offset, int limit) throws SQLException {
        return mapped(m -> m.kills(worldId, channelId, defKey, killerCid, killerName, partyId, mvp, from, to, offset, limit));
    }

    public List<StoreRow> participants(List<Long> ids) throws SQLException {
        return mapped(m -> m.participants(ids));
    }

    public int upsertStateInsertWildBossState(int value1, int value2, String value3, String value4, Object value5, long value6, long value7, Timestamp value8, Timestamp value9, Object value10, String value11) throws SQLException {
        return mapped(m -> m.upsertStateInsertWildBossState(value1, value2, value3, value4, value5, value6, value7, value8, value9, value10, value11));
    }

    public int insertKillInsertWildBossKill(int worldId, int channelId, String defKey, int mobId, Object killerCid, String killerName, Object partyId, int participantCid, String participantName, long participantDamage, int isMvp, Timestamp killedAt, Timestamp respawnAt) throws SQLException {
        return mapped(m -> m.insertKillInsertWildBossKill(worldId, channelId, defKey, mobId, killerCid, killerName, partyId, participantCid, participantName, participantDamage, isMvp, killedAt, respawnAt));
    }

    public int insertOpInsertWildBossOpLog(String value1, String value2, Object value3, Object value4, String value5, String value6) throws SQLException {
        return mapped(m -> m.insertOpInsertWildBossOpLog(value1, value2, value3, value4, value5, value6));
    }

    public record InsertKillInsertWildBossKillRow(int worldId, int channelId, String defKey, int mobId, Object killerCid, String killerName, Object partyId, int participantCid, String participantName, long participantDamage, int isMvp, Timestamp killedAt, Timestamp respawnAt) {}

    public void insertKillInsertWildBossKillBatch(List<InsertKillInsertWildBossKillRow> rows) throws SQLException {
        batch(rows, (m, row) -> m.insertKillInsertWildBossKill(row.worldId(), row.channelId(), row.defKey(), row.mobId(), row.killerCid(), row.killerName(), row.partyId(), row.participantCid(), row.participantName(), row.participantDamage(), row.isMvp(), row.killedAt(), row.respawnAt()));
    }
}
