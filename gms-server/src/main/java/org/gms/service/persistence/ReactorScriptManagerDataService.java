package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.ReactorScriptManagerDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class ReactorScriptManagerDataService extends MapperService<ReactorScriptManagerDataMapper> {
    @Autowired
    public ReactorScriptManagerDataService(ReactorScriptManagerDataMapper mapper) {
        super(ReactorScriptManagerDataMapper.class, mapper);
    }

    private ReactorScriptManagerDataService(Connection connection, boolean owned) {
        super(ReactorScriptManagerDataMapper.class, connection, owned);
    }

    public static ReactorScriptManagerDataService open() throws SQLException {
        return new ReactorScriptManagerDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> getDropsSelectReactordrops(int reactorid) throws SQLException {
        return mapped(m -> m.getDropsSelectReactordrops(reactorid));
    }
}
