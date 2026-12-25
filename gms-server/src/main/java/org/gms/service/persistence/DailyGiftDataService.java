package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.DailyGiftDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class DailyGiftDataService extends MapperService<DailyGiftDataMapper> {
    @Autowired
    public DailyGiftDataService(DailyGiftDataMapper mapper) {
        super(DailyGiftDataMapper.class, mapper);
    }

    private DailyGiftDataService(Connection connection, boolean owned) {
        super(DailyGiftDataMapper.class, connection, owned);
    }

    public static DailyGiftDataService open() throws SQLException {
        return new DailyGiftDataService(DatabaseConnection.getConnection(), true);
    }

    public int saveInsertDailyGiftState(int characterid, int giftDay, int giftClaimed, long giftLastClaim, int giftMonthKey, short premiumLeft) throws SQLException {
        return mapped(m -> m.saveInsertDailyGiftState(characterid, giftDay, giftClaimed, giftLastClaim, giftMonthKey, premiumLeft));
    }

    public List<StoreRow> loadSelectDailyGiftState(int characterid) throws SQLException {
        return mapped(m -> m.loadSelectDailyGiftState(characterid));
    }
}
