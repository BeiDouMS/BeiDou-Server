package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.FusionUseDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class FusionUseDataService extends MapperService<FusionUseDataMapper> {
    @Autowired
    public FusionUseDataService(FusionUseDataMapper mapper) {
        super(FusionUseDataMapper.class, mapper);
    }

    private FusionUseDataService(Connection connection, boolean owned) {
        super(FusionUseDataMapper.class, connection, owned);
    }

    public static FusionUseDataService open() throws SQLException {
        return new FusionUseDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> settleSelectShopitems(int value1, int value2) throws SQLException {
        return mapped(m -> m.settleSelectShopitems(value1, value2));
    }
}
