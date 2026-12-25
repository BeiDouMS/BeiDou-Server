package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import org.gms.dao.mapper.persistence.FamilyDailyResetDataMapper;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class FamilyDailyResetDataService extends MapperService<FamilyDailyResetDataMapper> {
    @Autowired
    public FamilyDailyResetDataService(FamilyDailyResetDataMapper mapper) {
        super(FamilyDailyResetDataMapper.class, mapper);
    }

    private FamilyDailyResetDataService(Connection connection, boolean owned) {
        super(FamilyDailyResetDataMapper.class, connection, owned);
    }

    public static FamilyDailyResetDataService open() throws SQLException {
        return new FamilyDailyResetDataService(DatabaseConnection.getConnection(), true);
    }

    public int resetEntitlementUsageUpdateFamilyCharacter(long lastresettime) throws SQLException {
        return mapped(m -> m.resetEntitlementUsageUpdateFamilyCharacter(lastresettime));
    }

    public int resetEntitlementUsageDeleteFamilyEntitlement(long timestamp) throws SQLException {
        return mapped(m -> m.resetEntitlementUsageDeleteFamilyEntitlement(timestamp));
    }
}
