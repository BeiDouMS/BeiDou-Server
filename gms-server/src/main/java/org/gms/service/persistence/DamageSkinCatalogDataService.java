package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.DamageSkinCatalogDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class DamageSkinCatalogDataService extends MapperService<DamageSkinCatalogDataMapper> {
    @Autowired
    public DamageSkinCatalogDataService(DamageSkinCatalogDataMapper mapper) {
        super(DamageSkinCatalogDataMapper.class, mapper);
    }

    private DamageSkinCatalogDataService(Connection connection, boolean owned) {
        super(DamageSkinCatalogDataMapper.class, connection, owned);
    }

    public static DamageSkinCatalogDataService open() throws SQLException {
        return new DamageSkinCatalogDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> loadOrSeedSelectXyDamageskinCatalog() throws SQLException {
        return mapped(m -> m.loadOrSeedSelectXyDamageskinCatalog());
    }
}
