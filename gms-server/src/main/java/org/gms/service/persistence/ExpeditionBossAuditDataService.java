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

    public static ExpeditionBossAuditDataService using(Connection connection) {
        return new ExpeditionBossAuditDataService(connection, false);
    }

    public Integer acquireAuditLock(String name) throws SQLException {
        return mapped(m -> m.acquireAuditLock(name));
    }

    public Integer releaseAuditLock(String name) throws SQLException {
        return mapped(m -> m.releaseAuditLock(name));
    }

    public boolean auditRecorded(int world, int channel, String type, int boss, Timestamp startAt, Timestamp killAt,
                                 long duration, Integer leader, Integer killer, long damage) throws SQLException {
        return mapped(m -> m.auditRecorded(world, channel, type, boss, startAt, killAt, duration, leader, killer, damage));
    }

    public int insertInsertExpeditionBossKillLog(int worldId, int channelId, String expeditionType, int bossMobId, String bossName, Object leaderCid, String leaderName, Timestamp startAt, Timestamp killAt, long durationMs, int participantCount, int partyMemberCount, Object killerCid, String killerName, Object mvpCid, String mvpName, long mvpDamage, long totalDamage, String damageDetail) throws SQLException {
        return mapped(m -> m.insertInsertExpeditionBossKillLog(worldId, channelId, expeditionType, bossMobId, bossName, leaderCid, leaderName, startAt, killAt, durationMs, participantCount, partyMemberCount, killerCid, killerName, mvpCid, mvpName, mvpDamage, totalDamage, damageDetail));
    }
}
