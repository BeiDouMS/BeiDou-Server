package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.VCoreDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class VCoreDataService extends MapperService<VCoreDataMapper> {
    @Autowired
    public VCoreDataService(VCoreDataMapper mapper) {
        super(VCoreDataMapper.class, mapper);
    }

    private VCoreDataService(Connection connection, boolean owned) {
        super(VCoreDataMapper.class, connection, owned);
    }

    public static VCoreDataService open() throws SQLException {
        return new VCoreDataService(DatabaseConnection.getConnection(), true);
    }

    public static VCoreDataService using(Connection connection) {
        return new VCoreDataService(connection, false);
    }

    public List<StoreRow> loadCoresSelectVcores(int characterid) throws SQLException {
        return mapped(m -> m.loadCoresSelectVcores(characterid));
    }

    public List<StoreRow> loadFragmentsSelectVcorefragments(int characterid) throws SQLException {
        return mapped(m -> m.loadFragmentsSelectVcorefragments(characterid));
    }

    public List<StoreRow> loadSlotExtendSelectVmatrixslots(int characterid) throws SQLException {
        return mapped(m -> m.loadSlotExtendSelectVmatrixslots(characterid));
    }

    public int saveCoresDeleteVcores(int characterid) throws SQLException {
        return mapped(m -> m.saveCoresDeleteVcores(characterid));
    }

    public int saveCoresInsertVcores(int characterid, int vcoreid, int skill1, int skill2, int skill3, int level, int exp, long dateexpire, int slot, int idx, int lock) throws SQLException {
        return mapped(m -> m.saveCoresInsertVcores(characterid, vcoreid, skill1, skill2, skill3, level, exp, dateexpire, slot, idx, lock));
    }

    public int saveFragmentsInsertVcorefragments(int characterid, int fragments) throws SQLException {
        return mapped(m -> m.saveFragmentsInsertVcorefragments(characterid, fragments));
    }

    public int saveSlotExtendDeleteVmatrixslots(int characterid) throws SQLException {
        return mapped(m -> m.saveSlotExtendDeleteVmatrixslots(characterid));
    }

    public int saveSlotExtendInsertVmatrixslots(int characterid, int slot, int extend) throws SQLException {
        return mapped(m -> m.saveSlotExtendInsertVmatrixslots(characterid, slot, extend));
    }

    public List<StoreRow> loadAllSelectVmatrixslots(int characterid) throws SQLException {
        return mapped(m -> m.loadAllSelectVmatrixslots(characterid));
    }

    public int saveAllInsertVmatrixslots(int characterid, int index, int index3) throws SQLException {
        return mapped(m -> m.saveAllInsertVmatrixslots(characterid, index, index3));
    }

    public record SaveCoresInsertVcoresRow(int characterid, int vcoreid, int skill1, int skill2, int skill3, int level, int exp, long dateexpire, int slot, int idx, int lock) {}

    public void saveCoresInsertVcoresBatch(List<SaveCoresInsertVcoresRow> rows) throws SQLException {
        batch(rows, (m, row) -> m.saveCoresInsertVcores(row.characterid(), row.vcoreid(), row.skill1(), row.skill2(), row.skill3(), row.level(), row.exp(), row.dateexpire(), row.slot(), row.idx(), row.lock()));
    }

    public record SaveSlotExtendInsertVmatrixslotsRow(int characterid, int slot, int extend) {}

    public void saveSlotExtendInsertVmatrixslotsBatch(List<SaveSlotExtendInsertVmatrixslotsRow> rows) throws SQLException {
        batch(rows, (m, row) -> m.saveSlotExtendInsertVmatrixslots(row.characterid(), row.slot(), row.extend()));
    }
}
