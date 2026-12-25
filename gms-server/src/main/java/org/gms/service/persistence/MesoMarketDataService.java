package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.MesoMarketDataMapper;
import org.gms.dao.model.GeneratedId;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class MesoMarketDataService extends MapperService<MesoMarketDataMapper> {
    @Autowired
    public MesoMarketDataService(MesoMarketDataMapper mapper) {
        super(MesoMarketDataMapper.class, mapper);
    }

    private MesoMarketDataService(Connection connection, boolean owned) {
        super(MesoMarketDataMapper.class, connection, owned);
    }

    public static MesoMarketDataService open() throws SQLException {
        return new MesoMarketDataService(DatabaseConnection.getConnection(), true);
    }

    public static MesoMarketDataService using(Connection connection) {
        return new MesoMarketDataService(connection, false);
    }

    public List<StoreRow> lockMatch(int worldId, boolean buying, int userId, long price) throws SQLException {
        return mapped(m -> m.lockMatch(worldId, buying, userId, price));
    }

    public List<StoreRow> listBook(int worldId, boolean buy, int depth) throws SQLException {
        return mapped(m -> m.listBook(worldId, buy, depth));
    }

    public int markClaimed(int characterId, boolean meso, boolean points) throws SQLException {
        return mapped(m -> m.markClaimed(characterId, meso, points));
    }

    public List<StoreRow> countToday(int userId) throws SQLException {
        return mapped(m -> m.countToday(userId));
    }

    public List<StoreRow> countOpen(int userId) throws SQLException {
        return mapped(m -> m.countOpen(userId));
    }

    public int insertOrder(int worldId, int userId, int characterId, boolean isBuy, long price, long count, long escrowMeso, GeneratedId generated) throws SQLException {
        return mapped(m -> m.insertOrder(worldId, userId, characterId, isBuy, price, count, escrowMeso, generated));
    }

    public List<StoreRow> selectLock(long id) throws SQLException {
        return mapped(m -> m.selectLock(id));
    }

    public int updateSeller(long value1, long value2, long value3, long value4, long id) throws SQLException {
        return mapped(m -> m.updateSeller(value1, value2, value3, value4, id));
    }

    public int updateBuyer(long value1, long value2, long id) throws SQLException {
        return mapped(m -> m.updateBuyer(value1, value2, id));
    }

    public int insertTrade(int worldId, long buyOrderId, long sellOrderId, long price, long count, long grossMeso, long taxMeso) throws SQLException {
        return mapped(m -> m.insertTrade(worldId, buyOrderId, sellOrderId, price, count, grossMeso, taxMeso));
    }

    public int updateCancel(long id) throws SQLException {
        return mapped(m -> m.updateCancel(id));
    }

    public List<StoreRow> selectPending(int characterId) throws SQLException {
        return mapped(m -> m.selectPending(characterId));
    }

    public int updateRestore(long value1, long value2, long value3, long id) throws SQLException {
        return mapped(m -> m.updateRestore(value1, value2, value3, id));
    }

    public List<StoreRow> selectOrders(int characterId) throws SQLException {
        return mapped(m -> m.selectOrders(characterId));
    }

    public List<StoreRow> selectLastPrice(int worldId) throws SQLException {
        return mapped(m -> m.selectLastPrice(worldId));
    }
}
