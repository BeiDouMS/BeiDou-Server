package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.TransferWorldDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class TransferWorldDataService extends MapperService<TransferWorldDataMapper> {
    @Autowired
    public TransferWorldDataService(TransferWorldDataMapper mapper) {
        super(TransferWorldDataMapper.class, mapper);
    }

    private TransferWorldDataService(Connection connection, boolean owned) {
        super(TransferWorldDataMapper.class, connection, owned);
    }

    public static TransferWorldDataService open() throws SQLException {
        return new TransferWorldDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> handlePacketSelectWorldtransfers(int characterid) throws SQLException {
        return mapped(m -> m.handlePacketSelectWorldtransfers(characterid));
    }
}
