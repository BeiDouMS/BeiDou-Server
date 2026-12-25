package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import org.gms.dao.mapper.persistence.CharacterDataMapper;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class CharacterDataService extends MapperService<CharacterDataMapper> {
    @Autowired
    public CharacterDataService(CharacterDataMapper mapper) {
        super(CharacterDataMapper.class, mapper);
    }

    private CharacterDataService(Connection connection, boolean owned) {
        super(CharacterDataMapper.class, connection, owned);
    }

    public static CharacterDataService open() throws SQLException {
        return new CharacterDataService(DatabaseConnection.getConnection(), true);
    }

    public int deleteCharacterByIdDeleteCharacterexplogs(int charid) throws SQLException {
        return mapped(m -> m.deleteCharacterByIdDeleteCharacterexplogs(charid));
    }
}
