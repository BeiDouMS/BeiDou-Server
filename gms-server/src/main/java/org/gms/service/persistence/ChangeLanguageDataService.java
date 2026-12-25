package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import org.gms.dao.mapper.persistence.ChangeLanguageDataMapper;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class ChangeLanguageDataService extends MapperService<ChangeLanguageDataMapper> {
    @Autowired
    public ChangeLanguageDataService(ChangeLanguageDataMapper mapper) {
        super(ChangeLanguageDataMapper.class, mapper);
    }

    private ChangeLanguageDataService(Connection connection, boolean owned) {
        super(ChangeLanguageDataMapper.class, connection, owned);
    }

    public static ChangeLanguageDataService open() throws SQLException {
        return new ChangeLanguageDataService(DatabaseConnection.getConnection(), true);
    }

    public int persistLanguageUpdateAccounts(int language, int id) throws SQLException {
        return mapped(m -> m.persistLanguageUpdateAccounts(language, id));
    }
}
