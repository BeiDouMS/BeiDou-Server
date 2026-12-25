package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import org.gms.dao.mapper.persistence.FamilyDataMapper;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class FamilyDataService extends MapperService<FamilyDataMapper> {
    @Autowired
    public FamilyDataService(FamilyDataMapper mapper) {
        super(FamilyDataMapper.class, mapper);
    }

    private FamilyDataService(Connection connection, boolean owned) {
        super(FamilyDataMapper.class, connection, owned);
    }

    public static FamilyDataService open() throws SQLException {
        return new FamilyDataService(DatabaseConnection.getConnection(), true);
    }

    public int setMessageUpdateFamilyCharacter(String precepts, int cid) throws SQLException {
        return mapped(m -> m.setMessageUpdateFamilyCharacter(precepts, cid));
    }
}
