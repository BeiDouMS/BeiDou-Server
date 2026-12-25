package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.DailyCheckinDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class DailyCheckinDataService extends MapperService<DailyCheckinDataMapper> {
    @Autowired
    public DailyCheckinDataService(DailyCheckinDataMapper mapper) {
        super(DailyCheckinDataMapper.class, mapper);
    }

    private DailyCheckinDataService(Connection connection, boolean owned) {
        super(DailyCheckinDataMapper.class, connection, owned);
    }

    public static DailyCheckinDataService open() throws SQLException {
        return new DailyCheckinDataService(DatabaseConnection.getConnection(), true);
    }

    public int saveInsertCheckinState(int characterid, int checkinDay, int checkinClaimed, long checkinLastClaim) throws SQLException {
        return mapped(m -> m.saveInsertCheckinState(characterid, checkinDay, checkinClaimed, checkinLastClaim));
    }

    public List<StoreRow> loadSelectCheckinState(int characterid) throws SQLException {
        return mapped(m -> m.loadSelectCheckinState(characterid));
    }
}
