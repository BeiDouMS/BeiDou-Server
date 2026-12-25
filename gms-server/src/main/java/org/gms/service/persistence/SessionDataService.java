package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import org.gms.dao.mapper.persistence.SessionDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class SessionDataService extends MapperService<SessionDataMapper> {
    @Autowired
    public SessionDataService(SessionDataMapper mapper) {
        super(SessionDataMapper.class, mapper);
    }

    private SessionDataService(Connection connection, boolean owned) {
        super(SessionDataMapper.class, connection, owned);
    }

    public static SessionDataService open() throws SQLException {
        return new SessionDataService(DatabaseConnection.getConnection(), true);
    }

    public static SessionDataService using(Connection connection) {
        return new SessionDataService(connection, false);
    }

    public int deleteExpiredHwidAccountsDeleteHwidaccounts() throws SQLException {
        return mapped(m -> m.deleteExpiredHwidAccountsDeleteHwidaccounts());
    }

    public List<StoreRow> getHwidsForAccountSelectHwidaccounts(int accountid) throws SQLException {
        return mapped(m -> m.getHwidsForAccountSelectHwidaccounts(accountid));
    }

    public int registerAccountAccessInsertHwidaccounts(int accountid, String hwid, Timestamp expiresat) throws SQLException {
        return mapped(m -> m.registerAccountAccessInsertHwidaccounts(accountid, hwid, expiresat));
    }

    public List<StoreRow> getHwidRelevanceSelectHwidaccounts(int accountid) throws SQLException {
        return mapped(m -> m.getHwidRelevanceSelectHwidaccounts(accountid));
    }

    public int updateAccountAccessUpdateHwidaccounts(int relevance, Timestamp expiresat, int accountid, String hwid) throws SQLException {
        return mapped(m -> m.updateAccountAccessUpdateHwidaccounts(relevance, expiresat, accountid, hwid));
    }
}
