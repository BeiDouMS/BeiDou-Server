package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import org.gms.dao.mapper.persistence.AcceptFamilyDataMapper;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class AcceptFamilyDataService extends MapperService<AcceptFamilyDataMapper> {
    @Autowired
    public AcceptFamilyDataService(AcceptFamilyDataMapper mapper) {
        super(AcceptFamilyDataMapper.class, mapper);
    }

    private AcceptFamilyDataService(Connection connection, boolean owned) {
        super(AcceptFamilyDataMapper.class, connection, owned);
    }

    public static AcceptFamilyDataService open() throws SQLException {
        return new AcceptFamilyDataService(DatabaseConnection.getConnection(), true);
    }

    public int insertNewFamilyRecordInsertFamilyCharacter(int cid, int familyid, int seniorid) throws SQLException {
        return mapped(m -> m.insertNewFamilyRecordInsertFamilyCharacter(cid, familyid, seniorid));
    }

    public int insertNewFamilyRecordUpdateCharacters(int familyid, int id) throws SQLException {
        return mapped(m -> m.insertNewFamilyRecordUpdateCharacters(familyid, id));
    }
}
