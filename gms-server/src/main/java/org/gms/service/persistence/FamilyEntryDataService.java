package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import org.gms.dao.mapper.persistence.FamilyEntryDataMapper;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class FamilyEntryDataService extends MapperService<FamilyEntryDataMapper> {
    @Autowired
    public FamilyEntryDataService(FamilyEntryDataMapper mapper) {
        super(FamilyEntryDataMapper.class, mapper);
    }

    private FamilyEntryDataService(Connection connection, boolean owned) {
        super(FamilyEntryDataMapper.class, connection, owned);
    }

    public static FamilyEntryDataService open() throws SQLException {
        return new FamilyEntryDataService(DatabaseConnection.getConnection(), true);
    }

    public static FamilyEntryDataService using(Connection connection) {
        return new FamilyEntryDataService(connection, false);
    }

    public int updateFamilyEntryDBUpdateFamilyCharacter(int familyid, int cid) throws SQLException {
        return mapped(m -> m.updateFamilyEntryDBUpdateFamilyCharacter(familyid, cid));
    }

    public int updateDBChangeFamilyUpdateFamilyCharacter(int familyid, int seniorid, int cid) throws SQLException {
        return mapped(m -> m.updateDBChangeFamilyUpdateFamilyCharacter(familyid, seniorid, cid));
    }

    public int updateCharacterFamilyDBUpdateCharacters(int familyid, int id) throws SQLException {
        return mapped(m -> m.updateCharacterFamilyDBUpdateCharacters(familyid, id));
    }

    public int useEntitlementInsertFamilyEntitlement(int entitlementid, int charid, long timestamp) throws SQLException {
        return mapped(m -> m.useEntitlementInsertFamilyEntitlement(entitlementid, charid, timestamp));
    }

    public int refundEntitlementDeleteFamilyEntitlement(int entitlementid, int charid) throws SQLException {
        return mapped(m -> m.refundEntitlementDeleteFamilyEntitlement(entitlementid, charid));
    }

    public int saveReputationUpdateFamilyCharacter(int reputation, int todaysrep, int totalreputation, int reptosenior, int cid) throws SQLException {
        return mapped(m -> m.saveReputationUpdateFamilyCharacter(reputation, todaysrep, totalreputation, reptosenior, cid));
    }
}
