package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import org.gms.dao.mapper.persistence.BanDataMapper;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class BanDataService extends MapperService<BanDataMapper> {
    @Autowired
    public BanDataService(BanDataMapper mapper) {
        super(BanDataMapper.class, mapper);
    }

    private BanDataService(Connection connection, boolean owned) {
        super(BanDataMapper.class, connection, owned);
    }

    public static BanDataService open() throws SQLException {
        return new BanDataService(DatabaseConnection.getConnection(), true);
    }

    public int executeInsertIpbans(String value1, String value2) throws SQLException {
        return mapped(m -> m.executeInsertIpbans(value1, value2));
    }
}
