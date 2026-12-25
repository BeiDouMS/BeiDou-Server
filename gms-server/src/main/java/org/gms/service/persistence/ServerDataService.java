package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.ServerDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class ServerDataService extends MapperService<ServerDataMapper> {
    @Autowired
    public ServerDataService(ServerDataMapper mapper) {
        super(ServerDataMapper.class, mapper);
    }

    private ServerDataService(Connection connection, boolean owned) {
        super(ServerDataMapper.class, connection, owned);
    }

    public static ServerDataService open() throws SQLException {
        return new ServerDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> loadAccountCharactersViewFromDbSelectCharacters(int accountid) throws SQLException {
        return mapped(m -> m.loadAccountCharactersViewFromDbSelectCharacters(accountid));
    }

    public List<StoreRow> loadAllAccountsCharactersViewSelectAccounts() throws SQLException {
        return mapped(m -> m.loadAllAccountsCharactersViewSelectAccounts());
    }
}
