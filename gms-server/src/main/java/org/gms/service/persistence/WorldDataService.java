package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.WorldDataMapper;
import org.gms.dao.model.GeneratedId;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class WorldDataService extends MapperService<WorldDataMapper> {
    @Autowired
    public WorldDataService(WorldDataMapper mapper) {
        super(WorldDataMapper.class, mapper);
    }

    private WorldDataService(Connection connection, boolean owned) {
        super(WorldDataMapper.class, connection, owned);
    }

    public static WorldDataService open() throws SQLException {
        return new WorldDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> getRelationshipCoupleFromDbSelectMarriages(int marriageid) throws SQLException {
        return mapped(m -> m.getRelationshipCoupleFromDbSelectMarriages(marriageid));
    }

    public List<StoreRow> getRelationshipCoupleFromDbSelectMarriages2(int husbandid, int wifeid) throws SQLException {
        return mapped(m -> m.getRelationshipCoupleFromDbSelectMarriages2(husbandid, wifeid));
    }

    public int setOfflineGuildStatusUpdateCharacters(int guildid, int guildrank, int id) throws SQLException {
        return mapped(m -> m.setOfflineGuildStatusUpdateCharacters(guildid, guildrank, id));
    }

    public int addRelationshipToDbInsertMarriages(int husbandid, int wifeid, GeneratedId generated) throws SQLException {
        return mapped(m -> m.addRelationshipToDbInsertMarriages(husbandid, wifeid, generated));
    }

    public int deleteRelationshipFromDbDeleteMarriages(int marriageid) throws SQLException {
        return mapped(m -> m.deleteRelationshipFromDbDeleteMarriages(marriageid));
    }
}
