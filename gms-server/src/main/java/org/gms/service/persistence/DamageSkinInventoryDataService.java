package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.DamageSkinInventoryDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class DamageSkinInventoryDataService extends MapperService<DamageSkinInventoryDataMapper> {
    @Autowired
    public DamageSkinInventoryDataService(DamageSkinInventoryDataMapper mapper) {
        super(DamageSkinInventoryDataMapper.class, mapper);
    }

    private DamageSkinInventoryDataService(Connection connection, boolean owned) {
        super(DamageSkinInventoryDataMapper.class, connection, owned);
    }

    public static DamageSkinInventoryDataService open() throws SQLException {
        return new DamageSkinInventoryDataService(DatabaseConnection.getConnection(), true);
    }

    public int addSkinInsertXyDamageskinInventory(int characterId, int skinId) throws SQLException {
        return mapped(m -> m.addSkinInsertXyDamageskinInventory(characterId, skinId));
    }

    public List<StoreRow> loadSkinsSelectXyDamageskinInventory(int characterId) throws SQLException {
        return mapped(m -> m.loadSkinsSelectXyDamageskinInventory(characterId));
    }
}
