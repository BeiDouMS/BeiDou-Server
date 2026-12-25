package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.EnterMTSDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class EnterMTSDataService extends MapperService<EnterMTSDataMapper> {
    @Autowired
    public EnterMTSDataService(EnterMTSDataMapper mapper) {
        super(EnterMTSDataMapper.class, mapper);
    }

    private EnterMTSDataService(Connection connection, boolean owned) {
        super(EnterMTSDataMapper.class, connection, owned);
    }

    public static EnterMTSDataService open() throws SQLException {
        return new EnterMTSDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> handlePacketSelectMtsItems() throws SQLException {
        return mapped(m -> m.handlePacketSelectMtsItems());
    }

    public List<StoreRow> handlePacketSelectMtsItems2() throws SQLException {
        return mapped(m -> m.handlePacketSelectMtsItems2());
    }

    public List<StoreRow> getNotYetSoldSelectMtsItems(int seller) throws SQLException {
        return mapped(m -> m.getNotYetSoldSelectMtsItems(seller));
    }

    public List<StoreRow> getTransferSelectMtsItems(int seller) throws SQLException {
        return mapped(m -> m.getTransferSelectMtsItems(seller));
    }
}
