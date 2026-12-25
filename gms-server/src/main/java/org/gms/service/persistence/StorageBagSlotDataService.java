package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.StorageBagSlotDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class StorageBagSlotDataService extends MapperService<StorageBagSlotDataMapper> {
    @Autowired
    public StorageBagSlotDataService(StorageBagSlotDataMapper mapper) {
        super(StorageBagSlotDataMapper.class, mapper);
    }

    private StorageBagSlotDataService(Connection connection, boolean owned) {
        super(StorageBagSlotDataMapper.class, connection, owned);
    }

    public static StorageBagSlotDataService open() throws SQLException {
        return new StorageBagSlotDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> loadSlotLimitSelectStorageBagSlot(int characterid, int kind) throws SQLException {
        return mapped(m -> m.loadSlotLimitSelectStorageBagSlot(characterid, kind));
    }

    public int saveSlotLimitInsertStorageBagSlot(int characterid, int kind, int slotLimit) throws SQLException {
        return mapped(m -> m.saveSlotLimitInsertStorageBagSlot(characterid, kind, slotLimit));
    }
}
