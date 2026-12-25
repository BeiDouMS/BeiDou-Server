package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.ArcaneForceDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class ArcaneForceDataService extends MapperService<ArcaneForceDataMapper> {
    @Autowired
    public ArcaneForceDataService(ArcaneForceDataMapper mapper) {
        super(ArcaneForceDataMapper.class, mapper);
    }

    private ArcaneForceDataService(Connection connection, boolean owned) {
        super(ArcaneForceDataMapper.class, connection, owned);
    }

    public static ArcaneForceDataService open() throws SQLException {
        return new ArcaneForceDataService(DatabaseConnection.getConnection(), true);
    }

    public static ArcaneForceDataService using(Connection connection) {
        return new ArcaneForceDataService(connection, false);
    }

    public List<StoreRow> loadFromSelectCharacterForce(int characterid) throws SQLException {
        return mapped(m -> m.loadFromSelectCharacterForce(characterid));
    }

    public int saveInsertCharacterForce(int characterid, int arcaneForce, int authenticForce) throws SQLException {
        return mapped(m -> m.saveInsertCharacterForce(characterid, arcaneForce, authenticForce));
    }

    public int saveUpdateCharacterForce(int arcaneLevel, int authenticLevel, int mysticUnlockMask, int mysticProgress, int mysticLevelGate, int characterid) throws SQLException {
        return mapped(m -> m.saveUpdateCharacterForce(arcaneLevel, authenticLevel, mysticUnlockMask, mysticProgress, mysticLevelGate, characterid));
    }
}
