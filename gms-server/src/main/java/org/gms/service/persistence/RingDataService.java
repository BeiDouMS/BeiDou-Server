package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.RingDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class RingDataService extends MapperService<RingDataMapper> {
    @Autowired
    public RingDataService(RingDataMapper mapper) {
        super(RingDataMapper.class, mapper);
    }

    private RingDataService(Connection connection, boolean owned) {
        super(RingDataMapper.class, connection, owned);
    }

    public static RingDataService open() throws SQLException {
        return new RingDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> loadFromDbSelectRings(int id) throws SQLException {
        return mapped(m -> m.loadFromDbSelectRings(id));
    }

    public int removeRingDeleteRings(int id) throws SQLException {
        return mapped(m -> m.removeRingDeleteRings(id));
    }

    public int removeRingUpdateInventoryequipment(int ringid) throws SQLException {
        return mapped(m -> m.removeRingUpdateInventoryequipment(ringid));
    }

    public int createRingInsertRings(int id, int itemid, int partnerRingId, int partnerChrId, String partnername) throws SQLException {
        return mapped(m -> m.createRingInsertRings(id, itemid, partnerRingId, partnerChrId, partnername));
    }

    public record RemoveRingDeleteRingsRow(int id) {}

    public void removeRingDeleteRingsBatch(List<RemoveRingDeleteRingsRow> rows) throws SQLException {
        batch(rows, (m, row) -> m.removeRingDeleteRings(row.id()));
    }

    public record RemoveRingUpdateInventoryequipmentRow(int ringid) {}

    public void removeRingUpdateInventoryequipmentBatch(List<RemoveRingUpdateInventoryequipmentRow> rows) throws SQLException {
        batch(rows, (m, row) -> m.removeRingUpdateInventoryequipment(row.ringid()));
    }
}
