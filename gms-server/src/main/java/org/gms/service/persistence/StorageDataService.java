package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.StorageDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class StorageDataService extends MapperService<StorageDataMapper> {
    @Autowired
    public StorageDataService(StorageDataMapper mapper) {
        super(StorageDataMapper.class, mapper);
    }

    private StorageDataService(Connection connection, boolean owned) {
        super(StorageDataMapper.class, connection, owned);
    }

    public static StorageDataService open() throws SQLException {
        return new StorageDataService(DatabaseConnection.getConnection(), true);
    }

    public static StorageDataService using(Connection connection) {
        return new StorageDataService(connection, false);
    }

    public int createInsertStorages(int accountid, int world) throws SQLException {
        return mapped(m -> m.createInsertStorages(accountid, world));
    }

    public List<StoreRow> loadOrCreateFromDBSelectStorages(int accountid, int world) throws SQLException {
        return mapped(m -> m.loadOrCreateFromDBSelectStorages(accountid, world));
    }

    public int saveToDBUpdateStorages(int slots, long meso, int storageid) throws SQLException {
        return mapped(m -> m.saveToDBUpdateStorages(slots, meso, storageid));
    }
}
