package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import org.gms.dao.mapper.persistence.PnpcDataMapper;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class PnpcDataService extends MapperService<PnpcDataMapper> {
    @Autowired
    public PnpcDataService(PnpcDataMapper mapper) {
        super(PnpcDataMapper.class, mapper);
    }

    private PnpcDataService(Connection connection, boolean owned) {
        super(PnpcDataMapper.class, connection, owned);
    }

    public static PnpcDataService open() throws SQLException {
        return new PnpcDataService(DatabaseConnection.getConnection(), true);
    }

    public int executeInsertPlife(int life, int f, int fh, int cy, int rx0, int rx1, String type, int x, int y, int world, int map, int mobtime, int hide) throws SQLException {
        return mapped(m -> m.executeInsertPlife(life, f, fh, cy, rx0, rx1, type, x, y, world, map, mobtime, hide));
    }
}
