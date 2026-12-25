package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import org.gms.dao.mapper.persistence.DueyDataMapper;
import org.gms.dao.model.GeneratedId;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class DueyDataService extends MapperService<DueyDataMapper> {
    @Autowired
    public DueyDataService(DueyDataMapper mapper) {
        super(DueyDataMapper.class, mapper);
    }

    private DueyDataService(Connection connection, boolean owned) {
        super(DueyDataMapper.class, connection, owned);
    }

    public static DueyDataService open() throws SQLException {
        return new DueyDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> getAccountCharacterIdFromCNAMESelectCharacters(String name) throws SQLException {
        return mapped(m -> m.getAccountCharacterIdFromCNAMESelectCharacters(name));
    }

    public List<StoreRow> showDueyNotificationSelectDueypackages(int receiverId) throws SQLException {
        return mapped(m -> m.showDueyNotificationSelectDueypackages(receiverId));
    }

    public int showDueyNotificationUpdateDueypackages(int receiverId) throws SQLException {
        return mapped(m -> m.showDueyNotificationUpdateDueypackages(receiverId));
    }

    public int removePackageFromDBDeleteDueypackages(int packageId) throws SQLException {
        return mapped(m -> m.removePackageFromDBDeleteDueypackages(packageId));
    }

    public List<StoreRow> loadPackagesSelectDueypackages(int receiverId) throws SQLException {
        return mapped(m -> m.loadPackagesSelectDueypackages(receiverId));
    }

    public int createPackageInsertDueypackages(int receiverId, String senderName, long mesos, Timestamp timeStamp, String message, int type, GeneratedId generated) throws SQLException {
        return mapped(m -> m.createPackageInsertDueypackages(receiverId, senderName, mesos, timeStamp, message, type, generated));
    }

    public List<StoreRow> dueyClaimPackageSelectDueypackages(int packageId) throws SQLException {
        return mapped(m -> m.dueyClaimPackageSelectDueypackages(packageId));
    }

    public List<StoreRow> runDueyExpireScheduleSelectDueypackages(Timestamp timeStamp) throws SQLException {
        return mapped(m -> m.runDueyExpireScheduleSelectDueypackages(timeStamp));
    }

    public int runDueyExpireScheduleDeleteDueypackages(Timestamp timeStamp) throws SQLException {
        return mapped(m -> m.runDueyExpireScheduleDeleteDueypackages(timeStamp));
    }
}
