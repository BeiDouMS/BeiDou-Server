package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.WhoDropsDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class WhoDropsDataService extends MapperService<WhoDropsDataMapper> {
    @Autowired
    public WhoDropsDataService(WhoDropsDataMapper mapper) {
        super(WhoDropsDataMapper.class, mapper);
    }

    private WhoDropsDataService(Connection connection, boolean owned) {
        super(WhoDropsDataMapper.class, connection, owned);
    }

    public static WhoDropsDataService open() throws SQLException {
        return new WhoDropsDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> executeSelectDropData(int itemid) throws SQLException {
        return mapped(m -> m.executeSelectDropData(itemid));
    }
}
