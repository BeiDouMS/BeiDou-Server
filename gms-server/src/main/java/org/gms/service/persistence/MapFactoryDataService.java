package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.MapFactoryDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class MapFactoryDataService extends MapperService<MapFactoryDataMapper> {
    @Autowired
    public MapFactoryDataService(MapFactoryDataMapper mapper) {
        super(MapFactoryDataMapper.class, mapper);
    }

    private MapFactoryDataService(Connection connection, boolean owned) {
        super(MapFactoryDataMapper.class, connection, owned);
    }

    public static MapFactoryDataService open() throws SQLException {
        return new MapFactoryDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> loadLifeFromDbSelectPlife(int map, int world) throws SQLException {
        return mapped(m -> m.loadLifeFromDbSelectPlife(map, world));
    }
}
