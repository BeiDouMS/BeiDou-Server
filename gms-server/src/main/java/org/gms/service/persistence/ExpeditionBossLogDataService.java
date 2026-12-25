package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import org.gms.dao.mapper.persistence.ExpeditionBossLogDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class ExpeditionBossLogDataService extends MapperService<ExpeditionBossLogDataMapper> {
    @Autowired
    public ExpeditionBossLogDataService(ExpeditionBossLogDataMapper mapper) {
        super(ExpeditionBossLogDataMapper.class, mapper);
    }

    private ExpeditionBossLogDataService(Connection connection, boolean owned) {
        super(ExpeditionBossLogDataMapper.class, connection, owned);
    }

    public static ExpeditionBossLogDataService open() throws SQLException {
        return new ExpeditionBossLogDataService(DatabaseConnection.getConnection(), true);
    }

    public static ExpeditionBossLogDataService using(Connection connection) {
        return new ExpeditionBossLogDataService(connection, false);
    }

    public int resetEntries(Timestamp cutoff, String type, boolean weekly) throws SQLException {
        return mapped(m -> m.resetEntries(cutoff, type, weekly));
    }

    public List<StoreRow> countEntries(int cid, String type, Timestamp cutoff, boolean weekly) throws SQLException {
        return mapped(m -> m.countEntries(cid, type, cutoff, weekly));
    }

    public int insertEntry(int cid, String type, boolean weekly) throws SQLException {
        return mapped(m -> m.insertEntry(cid, type, weekly));
    }

    public List<StoreRow> chargePartySelectBosslogDaily(int characterid, String bosstype, Timestamp attempttime) throws SQLException {
        return mapped(m -> m.chargePartySelectBosslogDaily(characterid, bosstype, attempttime));
    }

    public int chargePartyInsertBosslogDaily(int characterid, String bosstype) throws SQLException {
        return mapped(m -> m.chargePartyInsertBosslogDaily(characterid, bosstype));
    }
}
