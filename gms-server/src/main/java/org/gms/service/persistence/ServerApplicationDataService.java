package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.ServerApplicationDataMapper;
import org.gms.dao.model.StoreRow;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class ServerApplicationDataService extends MapperService<ServerApplicationDataMapper> {
    @Autowired
    public ServerApplicationDataService(ServerApplicationDataMapper mapper) {
        super(ServerApplicationDataMapper.class, mapper);
    }

    private ServerApplicationDataService(Connection connection, boolean owned) {
        super(ServerApplicationDataMapper.class, connection, owned);
    }

    public static ServerApplicationDataService using(Connection connection) {
        return new ServerApplicationDataService(connection, false);
    }

    private int createSchema(String schema) throws SQLException {
        return mapped(m -> m.createSchema(schema));
    }

    public List<StoreRow> initDbSelectInformationSchema(String schemaName) throws SQLException {
        return mapped(m -> m.initDbSelectInformationSchema(schemaName));
    }

    public void initializeSchema(String name) throws SQLException {
        if (name == null || !name.matches("[a-zA-Z0-9_]{1,64}")) throw new SQLException("schema", "42000");
        createSchema(name);
    }
}
