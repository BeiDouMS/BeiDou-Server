package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.GameHelperDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class GameHelperDataService extends MapperService<GameHelperDataMapper> {
    @Autowired
    public GameHelperDataService(GameHelperDataMapper mapper) {
        super(GameHelperDataMapper.class, mapper);
    }

    private GameHelperDataService(Connection connection, boolean owned) {
        super(GameHelperDataMapper.class, connection, owned);
    }

    public static GameHelperDataService open() throws SQLException {
        return new GameHelperDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> equippedItems(List<Integer> ids) throws SQLException {
        return mapped(m -> m.equippedItems(ids));
    }

    public List<StoreRow> marketItems(int itemId) throws SQLException {
        return mapped(m -> m.marketItems(itemId));
    }
}
