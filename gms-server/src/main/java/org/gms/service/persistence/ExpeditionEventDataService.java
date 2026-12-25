package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import org.gms.dao.mapper.persistence.ExpeditionEventDataMapper;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class ExpeditionEventDataService extends MapperService<ExpeditionEventDataMapper> {
    @Autowired
    public ExpeditionEventDataService(ExpeditionEventDataMapper mapper) {
        super(ExpeditionEventDataMapper.class, mapper);
    }

    private ExpeditionEventDataService(Connection connection, boolean owned) {
        super(ExpeditionEventDataMapper.class, connection, owned);
    }

    public static ExpeditionEventDataService open() throws SQLException {
        return new ExpeditionEventDataService(DatabaseConnection.getConnection(), true);
    }

    public int logEventInsertExpeditionBossEventLog(int value1, int value2, String value3, int value4, String value5, String value6, String value7) throws SQLException {
        return mapped(m -> m.logEventInsertExpeditionBossEventLog(value1, value2, value3, value4, value5, value6, value7));
    }

    public int logOpInsertExpeditionBossOpLog(String value1, String value2, String value3, Object value4, String value5) throws SQLException {
        return mapped(m -> m.logOpInsertExpeditionBossOpLog(value1, value2, value3, value4, value5));
    }
}
