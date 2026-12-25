package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import org.gms.dao.mapper.persistence.ExpeditionBossQueryDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class ExpeditionBossQueryDataService extends MapperService<ExpeditionBossQueryDataMapper> {
    @Autowired
    public ExpeditionBossQueryDataService(ExpeditionBossQueryDataMapper mapper) {
        super(ExpeditionBossQueryDataMapper.class, mapper);
    }

    private ExpeditionBossQueryDataService(Connection connection, boolean owned) {
        super(ExpeditionBossQueryDataMapper.class, connection, owned);
    }

    public static ExpeditionBossQueryDataService open() throws SQLException {
        return new ExpeditionBossQueryDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> queryStats(boolean byBoss, Timestamp from, Timestamp to) throws SQLException {
        return mapped(m -> m.queryStats(byBoss, from, to));
    }

    public List<StoreRow> queryOps(String operator, String expeditionType, Timestamp from, Timestamp to, int offset, int limit) throws SQLException {
        return mapped(m -> m.queryOps(operator, expeditionType, from, to, offset, limit));
    }

    public List<StoreRow> queryEvents(String expeditionType, Integer characterId, String characterName, String eventType, Timestamp from, Timestamp to, int offset, int limit) throws SQLException {
        return mapped(m -> m.queryEvents(expeditionType, characterId, characterName, eventType, from, to, offset, limit));
    }

    public List<StoreRow> queryKills(Integer worldId, Integer channelId, String expeditionType, String bossName, Integer leaderCid, String leaderName, Integer killerCid, String killerName, Integer mvpCid, Timestamp from, Timestamp to, int offset, int limit) throws SQLException {
        return mapped(m -> m.queryKills(worldId, channelId, expeditionType, bossName, leaderCid, leaderName, killerCid, killerName, mvpCid, from, to, offset, limit));
    }

    public List<StoreRow> queryUsage(Integer worldId, String bossType, Integer cid, String name, Boolean weekly, int offset, int limit, Timestamp cutoff) throws SQLException {
        return mapped(m -> m.queryUsage(worldId, bossType, cid, name, weekly, offset, limit, cutoff));
    }
}
