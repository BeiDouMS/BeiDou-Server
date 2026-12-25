package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.PlayerNPCDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class PlayerNPCDataService extends MapperService<PlayerNPCDataMapper> {
    @Autowired
    public PlayerNPCDataService(PlayerNPCDataMapper mapper) {
        super(PlayerNPCDataMapper.class, mapper);
    }

    private PlayerNPCDataService(Connection connection, boolean owned) {
        super(PlayerNPCDataMapper.class, connection, owned);
    }

    public static PlayerNPCDataService open() throws SQLException {
        return new PlayerNPCDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> removePlayerNPCInternalSelectPlayernpcs(String name, Integer mapId) throws SQLException {
        return mapped(m -> m.removePlayerNPCInternalSelectPlayernpcs(name, mapId));
    }

    public int updatePlayerNPCPositionUpdatePlayernpcs(int x, int cy, int fh, int rx0, int rx1, int id) throws SQLException {
        return mapped(m -> m.updatePlayerNPCPositionUpdatePlayernpcs(x, cy, fh, rx0, rx1, id));
    }

    public List<StoreRow> fetchAvailableScriptIdsFromDbSelectPlayernpcs(int scriptid, int scriptid2) throws SQLException {
        return mapped(m -> m.fetchAvailableScriptIdsFromDbSelectPlayernpcs(scriptid, scriptid2));
    }

    public int removePlayerNPCInternalDeletePlayernpcs(int id) throws SQLException {
        return mapped(m -> m.removePlayerNPCInternalDeletePlayernpcs(id));
    }

    public int removePlayerNPCInternalDeletePlayernpcsEquip(int npcid) throws SQLException {
        return mapped(m -> m.removePlayerNPCInternalDeletePlayernpcsEquip(npcid));
    }

    public List<StoreRow> removeAllPlayerNPCSelectPlayernpcs() throws SQLException {
        return mapped(m -> m.removeAllPlayerNPCSelectPlayernpcs());
    }

    public int removeAllPlayerNPCDeletePlayernpcs() throws SQLException {
        return mapped(m -> m.removeAllPlayerNPCDeletePlayernpcs());
    }

    public int removeAllPlayerNPCDeletePlayernpcsEquip() throws SQLException {
        return mapped(m -> m.removeAllPlayerNPCDeletePlayernpcsEquip());
    }

    public int removeAllPlayerNPCDeletePlayernpcsField() throws SQLException {
        return mapped(m -> m.removeAllPlayerNPCDeletePlayernpcsField());
    }
}
