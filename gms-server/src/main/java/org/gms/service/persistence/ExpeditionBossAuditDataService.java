package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import org.gms.dao.mapper.persistence.ExpeditionBossAuditDataMapper;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class ExpeditionBossAuditDataService extends MapperService<ExpeditionBossAuditDataMapper> {
    @Autowired
    public ExpeditionBossAuditDataService(ExpeditionBossAuditDataMapper mapper) {
        super(ExpeditionBossAuditDataMapper.class, mapper);
    }

    private ExpeditionBossAuditDataService(Connection connection, boolean owned) {
        super(ExpeditionBossAuditDataMapper.class, connection, owned);
    }

    public static ExpeditionBossAuditDataService open() throws SQLException {
        return new ExpeditionBossAuditDataService(DatabaseConnection.getConnection(), true);
    }

    public int insertInsertExpeditionBossKillLog(int worldId, int channelId, String expeditionType, int bossMobId, String bossName, Object leaderCid, String leaderName, Timestamp startAt, Timestamp killAt, long durationMs, int participantCount, int partyMemberCount, Object killerCid, String killerName, Object mvpCid, String mvpName, long mvpDamage, long totalDamage, String damageDetail) throws SQLException {
        return mapped(m -> m.insertInsertExpeditionBossKillLog(worldId, channelId, expeditionType, bossMobId, bossName, leaderCid, leaderName, startAt, killAt, durationMs, participantCount, partyMemberCount, killerCid, killerName, mvpCid, mvpName, mvpDamage, totalDamage, damageDetail));
    }
}
