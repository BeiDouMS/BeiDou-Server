package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.ShopDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class ShopDataService extends MapperService<ShopDataMapper> {
    @Autowired
    public ShopDataService(ShopDataMapper mapper) {
        super(ShopDataMapper.class, mapper);
    }

    private ShopDataService(Connection connection, boolean owned) {
        super(ShopDataMapper.class, connection, owned);
    }

    public static ShopDataService open() throws SQLException {
        return new ShopDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> createFromDBSelectShops(int shopid) throws SQLException {
        return mapped(m -> m.createFromDBSelectShops(shopid));
    }

    public List<StoreRow> createFromDBSelectShops2(int npcid) throws SQLException {
        return mapped(m -> m.createFromDBSelectShops2(npcid));
    }

    public List<StoreRow> createFromDBSelectShopitems(int shopid) throws SQLException {
        return mapped(m -> m.createFromDBSelectShopitems(shopid));
    }
}
