package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.RingActionDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class RingActionDataService extends MapperService<RingActionDataMapper> {
    @Autowired
    public RingActionDataService(RingActionDataMapper mapper) {
        super(RingActionDataMapper.class, mapper);
    }

    private RingActionDataService(Connection connection, boolean owned) {
        super(RingActionDataMapper.class, connection, owned);
    }

    public static RingActionDataService open() throws SQLException {
        return new RingActionDataService(DatabaseConnection.getConnection(), true);
    }

    public static RingActionDataService using(Connection connection) {
        return new RingActionDataService(connection, false);
    }

    public int eraseEngagementOfflineUpdateCharacters(int id) throws SQLException {
        return mapped(m -> m.eraseEngagementOfflineUpdateCharacters(id));
    }

    public List<StoreRow> breakEngagementOfflineSelectCharacters(int id) throws SQLException {
        return mapped(m -> m.breakEngagementOfflineSelectCharacters(id));
    }

    public int breakEngagementOfflineUpdateInventoryitems(int itemid, int characterid) throws SQLException {
        return mapped(m -> m.breakEngagementOfflineUpdateInventoryitems(itemid, characterid));
    }
}
