package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import org.gms.dao.mapper.persistence.PmobDataMapper;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class PmobDataService extends MapperService<PmobDataMapper> {
    @Autowired
    public PmobDataService(PmobDataMapper mapper) {
        super(PmobDataMapper.class, mapper);
    }

    private PmobDataService(Connection connection, boolean owned) {
        super(PmobDataMapper.class, connection, owned);
    }

    public static PmobDataService open() throws SQLException {
        return new PmobDataService(DatabaseConnection.getConnection(), true);
    }

    public int executeInsertPlife(int life, int f, int fh, int cy, int rx0, int rx1, String type, int x, int y, int world, int map, int mobtime, int hide) throws SQLException {
        return mapped(m -> m.executeInsertPlife(life, f, fh, cy, rx0, rx1, type, x, y, world, map, mobtime, hide));
    }
}
