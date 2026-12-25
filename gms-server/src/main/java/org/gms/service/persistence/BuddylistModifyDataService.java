package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.BuddylistModifyDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class BuddylistModifyDataService extends MapperService<BuddylistModifyDataMapper> {
    @Autowired
    public BuddylistModifyDataService(BuddylistModifyDataMapper mapper) {
        super(BuddylistModifyDataMapper.class, mapper);
    }

    private BuddylistModifyDataService(Connection connection, boolean owned) {
        super(BuddylistModifyDataMapper.class, connection, owned);
    }

    public static BuddylistModifyDataService open() throws SQLException {
        return new BuddylistModifyDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> getCharacterIdAndNameFromDatabaseSelectCharacters(String name) throws SQLException {
        return mapped(m -> m.getCharacterIdAndNameFromDatabaseSelectCharacters(name));
    }

    public List<StoreRow> handlePacketSelectBuddies(int characterid) throws SQLException {
        return mapped(m -> m.handlePacketSelectBuddies(characterid));
    }

    public List<StoreRow> handlePacketSelectBuddies2(int characterid, int buddyid) throws SQLException {
        return mapped(m -> m.handlePacketSelectBuddies2(characterid, buddyid));
    }

    public int handlePacketInsertBuddies(int characterid, int buddyid, String group) throws SQLException {
        return mapped(m -> m.handlePacketInsertBuddies(characterid, buddyid, group));
    }

    public List<StoreRow> handlePacketSelectCharacters(int id) throws SQLException {
        return mapped(m -> m.handlePacketSelectCharacters(id));
    }

    public int handlePacketDeleteBuddies(int characterid, int buddyid) throws SQLException {
        return mapped(m -> m.handlePacketDeleteBuddies(characterid, buddyid));
    }

    public int handlePacketInsertBuddies2(int characterid, int buddyid, String group) throws SQLException {
        return mapped(m -> m.handlePacketInsertBuddies2(characterid, buddyid, group));
    }

    public int handlePacketUpdateBuddies(int characterid, int buddyid) throws SQLException {
        return mapped(m -> m.handlePacketUpdateBuddies(characterid, buddyid));
    }
}
