package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.CashShopDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class CashShopDataService extends MapperService<CashShopDataMapper> {
    @Autowired
    public CashShopDataService(CashShopDataMapper mapper) {
        super(CashShopDataMapper.class, mapper);
    }

    private CashShopDataService(Connection connection, boolean owned) {
        super(CashShopDataMapper.class, connection, owned);
    }

    public static CashShopDataService open() throws SQLException {
        return new CashShopDataService(DatabaseConnection.getConnection(), true);
    }

    public static CashShopDataService using(Connection connection) {
        return new CashShopDataService(connection, false);
    }

    public int giftInsertGifts(int value1, String value2, String value3, int value4, int value5) throws SQLException {
        return mapped(m -> m.giftInsertGifts(value1, value2, value3, value4, value5));
    }

    public List<StoreRow> loadGiftsSelectGifts(int to) throws SQLException {
        return mapped(m -> m.loadGiftsSelectGifts(to));
    }

    public int loadGiftsDeleteGifts(int to) throws SQLException {
        return mapped(m -> m.loadGiftsDeleteGifts(to));
    }

    public int saveUpdateAccounts(int nxCredit, int maplePoint, int nxPrepaid, int id) throws SQLException {
        return mapped(m -> m.saveUpdateAccounts(nxCredit, maplePoint, nxPrepaid, id));
    }

    public int saveDeleteWishlists(int charid) throws SQLException {
        return mapped(m -> m.saveDeleteWishlists(charid));
    }

    public int saveInsertWishlists(int value1, int value2) throws SQLException {
        return mapped(m -> m.saveInsertWishlists(value1, value2));
    }
}
