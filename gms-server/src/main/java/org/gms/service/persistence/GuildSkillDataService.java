package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.GuildSkillDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class GuildSkillDataService extends MapperService<GuildSkillDataMapper> {
    @Autowired
    public GuildSkillDataService(GuildSkillDataMapper mapper) {
        super(GuildSkillDataMapper.class, mapper);
    }

    private GuildSkillDataService(Connection connection, boolean owned) {
        super(GuildSkillDataMapper.class, connection, owned);
    }

    public static GuildSkillDataService open() throws SQLException {
        return new GuildSkillDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> loadFromDbSelectGuildskills(int guildid) throws SQLException {
        return mapped(m -> m.loadFromDbSelectGuildskills(guildid));
    }

    public int flushToDbDeleteGuildskills(int guildid) throws SQLException {
        return mapped(m -> m.flushToDbDeleteGuildskills(guildid));
    }

    public int flushToDbInsertGuildskills(int guildid, int skillid, byte level, long timestamp, String purchaser, String activator) throws SQLException {
        return mapped(m -> m.flushToDbInsertGuildskills(guildid, skillid, level, timestamp, purchaser, activator));
    }
}
