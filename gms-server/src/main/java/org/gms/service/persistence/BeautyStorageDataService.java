package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.BeautyStorageDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class BeautyStorageDataService extends MapperService<BeautyStorageDataMapper> {
    @Autowired
    public BeautyStorageDataService(BeautyStorageDataMapper mapper) {
        super(BeautyStorageDataMapper.class, mapper);
    }

    private BeautyStorageDataService(Connection connection, boolean owned) {
        super(BeautyStorageDataMapper.class, connection, owned);
    }

    public static BeautyStorageDataService open() throws SQLException {
        return new BeautyStorageDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> loadAllSelectBeautystorage(int characterid) throws SQLException {
        return mapped(m -> m.loadAllSelectBeautystorage(characterid));
    }

    public int saveInsertBeautystorage(int characterid, int slot, int slottype, int gender, int skin, int hair, int face, int hat, int top, int bottom, int shoes, int weapon, int cashweapon) throws SQLException {
        return mapped(m -> m.saveInsertBeautystorage(characterid, slot, slottype, gender, skin, hair, face, hat, top, bottom, shoes, weapon, cashweapon));
    }

    public int deleteDeleteBeautystorage(int characterid, int slot, int slottype) throws SQLException {
        return mapped(m -> m.deleteDeleteBeautystorage(characterid, slot, slottype));
    }

    public List<StoreRow> getUnlockedSlotsSelectBeautyunlock(int characterid) throws SQLException {
        return mapped(m -> m.getUnlockedSlotsSelectBeautyunlock(characterid));
    }

    public int setUnlockedSlotsInsertBeautyunlock(int characterid, int slots) throws SQLException {
        return mapped(m -> m.setUnlockedSlotsInsertBeautyunlock(characterid, slots));
    }
}
