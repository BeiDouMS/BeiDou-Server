package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.ColoringPrismStorageDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class ColoringPrismStorageDataService extends MapperService<ColoringPrismStorageDataMapper> {
    @Autowired
    public ColoringPrismStorageDataService(ColoringPrismStorageDataMapper mapper) {
        super(ColoringPrismStorageDataMapper.class, mapper);
    }

    private ColoringPrismStorageDataService(Connection connection, boolean owned) {
        super(ColoringPrismStorageDataMapper.class, connection, owned);
    }

    public static ColoringPrismStorageDataService open() throws SQLException {
        return new ColoringPrismStorageDataService(DatabaseConnection.getConnection(), true);
    }

    public static ColoringPrismStorageDataService using(Connection connection) {
        return new ColoringPrismStorageDataService(connection, false);
    }

    public int upsertUpdateCharacters(String prefix, int shue, int schroma, int sbright, int id) throws SQLException {
        return mapped(m -> m.upsertUpdateCharacters(prefix, shue, schroma, sbright, id));
    }

    public int upsertInsertSkilltints(Object characterid, Object skillid, Object tinthue, Object tintchroma, Object tintbright) throws SQLException {
        return mapped(m -> m.upsertInsertSkilltints(characterid, skillid, tinthue, tintchroma, tintbright));
    }

    public int upsertUpdateInventoryequipment(Object tintfxhue, Object tintfxchroma, Object tintfxbright, Object characterid, Object itemid) throws SQLException {
        return mapped(m -> m.upsertUpdateInventoryequipment(tintfxhue, tintfxchroma, tintfxbright, characterid, itemid));
    }

    public int upsertUpdateInventoryitems(Object efftinthue, Object efftintchroma, Object efftintbright, Object characterid, Object itemid) throws SQLException {
        return mapped(m -> m.upsertUpdateInventoryitems(efftinthue, efftintchroma, efftintbright, characterid, itemid));
    }

    public int upsertUpdateInventoryequipment2(Object tinthue, Object tintchroma, Object tintbright, Object characterid, Object itemid) throws SQLException {
        return mapped(m -> m.upsertUpdateInventoryequipment2(tinthue, tintchroma, tintbright, characterid, itemid));
    }

    public int deleteUpdateCharacters(String prefix, int id) throws SQLException {
        return mapped(m -> m.deleteUpdateCharacters(prefix, id));
    }

    public int deleteDeleteSkilltints(Object characterid, Object skillid) throws SQLException {
        return mapped(m -> m.deleteDeleteSkilltints(characterid, skillid));
    }

    public int deleteDeleteCharacterExtraTints(Object characterid, Object tintKey) throws SQLException {
        return mapped(m -> m.deleteDeleteCharacterExtraTints(characterid, tintKey));
    }

    public int deleteUpdateInventoryequipment(Object characterid, Object itemid) throws SQLException {
        return mapped(m -> m.deleteUpdateInventoryequipment(characterid, itemid));
    }

    public int deleteUpdateInventoryitems(Object characterid, Object itemid) throws SQLException {
        return mapped(m -> m.deleteUpdateInventoryitems(characterid, itemid));
    }

    public int deleteUpdateInventoryequipment2(Object characterid, Object itemid) throws SQLException {
        return mapped(m -> m.deleteUpdateInventoryequipment2(characterid, itemid));
    }

    public int upsertExtraInsertCharacterExtraTints(Object characterid, Object tintKey, Object tinthue, Object tintchroma, Object tintbright) throws SQLException {
        return mapped(m -> m.upsertExtraInsertCharacterExtraTints(characterid, tintKey, tinthue, tintchroma, tintbright));
    }

    public List<StoreRow> loadFromDbSelectCharacters(int id) throws SQLException {
        return mapped(m -> m.loadFromDbSelectCharacters(id));
    }

    public List<StoreRow> loadFromDbSelectInventoryitems(int characterid) throws SQLException {
        return mapped(m -> m.loadFromDbSelectInventoryitems(characterid));
    }

    public List<StoreRow> loadFromDbSelectInventoryitems2(int characterid) throws SQLException {
        return mapped(m -> m.loadFromDbSelectInventoryitems2(characterid));
    }

    public List<StoreRow> loadFromDbSelectSkilltints(int characterid) throws SQLException {
        return mapped(m -> m.loadFromDbSelectSkilltints(characterid));
    }

    public List<StoreRow> loadFromDbSelectCharacterExtraTints(int characterid) throws SQLException {
        return mapped(m -> m.loadFromDbSelectCharacterExtraTints(characterid));
    }

    public List<StoreRow> readyForDbSelectCharacterExtraTints() throws SQLException {
        return mapped(m -> m.readyForDbSelectCharacterExtraTints());
    }
}
