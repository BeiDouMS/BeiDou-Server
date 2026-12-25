package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.MarketTradeLogDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class MarketTradeLogDataService extends MapperService<MarketTradeLogDataMapper> {
    @Autowired
    public MarketTradeLogDataService(MarketTradeLogDataMapper mapper) {
        super(MarketTradeLogDataMapper.class, mapper);
    }

    private MarketTradeLogDataService(Connection connection, boolean owned) {
        super(MarketTradeLogDataMapper.class, connection, owned);
    }

    public static MarketTradeLogDataService open() throws SQLException {
        return new MarketTradeLogDataService(DatabaseConnection.getConnection(), true);
    }

    public int recordInsertMarketTradeLog(int value1, long value2, int value3, String value4, String value5, int value6) throws SQLException {
        return mapped(m -> m.recordInsertMarketTradeLog(value1, value2, value3, value4, value5, value6));
    }

    public List<StoreRow> statsSelectMarketTradeLog(int itemid) throws SQLException {
        return mapped(m -> m.statsSelectMarketTradeLog(itemid));
    }

    public List<StoreRow> statsSelectMarketTradeLog2(int itemid) throws SQLException {
        return mapped(m -> m.statsSelectMarketTradeLog2(itemid));
    }
}
