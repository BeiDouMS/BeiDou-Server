package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.TransferNameDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class TransferNameDataService extends MapperService<TransferNameDataMapper> {
    @Autowired
    public TransferNameDataService(TransferNameDataMapper mapper) {
        super(TransferNameDataMapper.class, mapper);
    }

    private TransferNameDataService(Connection connection, boolean owned) {
        super(TransferNameDataMapper.class, connection, owned);
    }

    public static TransferNameDataService open() throws SQLException {
        return new TransferNameDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> handlePacketSelectNamechanges(int characterid) throws SQLException {
        return mapped(m -> m.handlePacketSelectNamechanges(characterid));
    }
}
