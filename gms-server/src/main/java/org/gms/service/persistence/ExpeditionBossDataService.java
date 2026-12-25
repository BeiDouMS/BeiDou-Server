package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import org.gms.dao.mapper.persistence.ExpeditionBossDataMapper;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class ExpeditionBossDataService extends MapperService<ExpeditionBossDataMapper> {
    @Autowired
    public ExpeditionBossDataService(ExpeditionBossDataMapper mapper) {
        super(ExpeditionBossDataMapper.class, mapper);
    }

    private ExpeditionBossDataService(Connection connection, boolean owned) {
        super(ExpeditionBossDataMapper.class, connection, owned);
    }

    public static ExpeditionBossDataService open() throws SQLException {
        return new ExpeditionBossDataService(DatabaseConnection.getConnection(), true);
    }

    public int resetUsage(int cid, String type, boolean weekly) throws SQLException {
        return mapped(m -> m.resetUsage(cid, type, weekly));
    }
}
