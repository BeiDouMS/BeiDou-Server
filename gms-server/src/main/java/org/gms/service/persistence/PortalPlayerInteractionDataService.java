package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.PortalPlayerInteractionDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class PortalPlayerInteractionDataService extends MapperService<PortalPlayerInteractionDataMapper> {
    @Autowired
    public PortalPlayerInteractionDataService(PortalPlayerInteractionDataMapper mapper) {
        super(PortalPlayerInteractionDataMapper.class, mapper);
    }

    private PortalPlayerInteractionDataService(Connection connection, boolean owned) {
        super(PortalPlayerInteractionDataMapper.class, connection, owned);
    }

    public static PortalPlayerInteractionDataService open() throws SQLException {
        return new PortalPlayerInteractionDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> hasLevel30CharacterSelectCharacters(int accountid) throws SQLException {
        return mapped(m -> m.hasLevel30CharacterSelectCharacters(accountid));
    }
}
