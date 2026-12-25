package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.BuddyListDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class BuddyListDataService extends MapperService<BuddyListDataMapper> {
    @Autowired
    public BuddyListDataService(BuddyListDataMapper mapper) {
        super(BuddyListDataMapper.class, mapper);
    }

    private BuddyListDataService(Connection connection, boolean owned) {
        super(BuddyListDataMapper.class, connection, owned);
    }

    public static BuddyListDataService open() throws SQLException {
        return new BuddyListDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> loadFromDbSelectBuddies(int characterid) throws SQLException {
        return mapped(m -> m.loadFromDbSelectBuddies(characterid));
    }

    public int loadFromDbDeleteBuddies(int characterid) throws SQLException {
        return mapped(m -> m.loadFromDbDeleteBuddies(characterid));
    }

    public int addBuddyRequestDeleteBuddies(int characterid, int buddyid) throws SQLException {
        return mapped(m -> m.addBuddyRequestDeleteBuddies(characterid, buddyid));
    }

    public int addBuddyRequestInsertBuddies(int characterid, int buddyid, String group) throws SQLException {
        return mapped(m -> m.addBuddyRequestInsertBuddies(characterid, buddyid, group));
    }
}
