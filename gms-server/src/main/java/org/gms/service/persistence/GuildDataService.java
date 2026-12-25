package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.GuildDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class GuildDataService extends MapperService<GuildDataMapper> {
    @Autowired
    public GuildDataService(GuildDataMapper mapper) {
        super(GuildDataMapper.class, mapper);
    }

    private GuildDataService(Connection connection, boolean owned) {
        super(GuildDataMapper.class, connection, owned);
    }

    public static GuildDataService open() throws SQLException {
        return new GuildDataService(DatabaseConnection.getConnection(), true);
    }

    public List<StoreRow> findById(int guildid) throws SQLException {
        return mapped(m -> m.findById(guildid));
    }

    public List<StoreRow> members(int guildid) throws SQLException {
        return mapped(m -> m.members(guildid));
    }

    public int updateGuild(int gP, int logo, int logoColor, int logoBG, int logoBGColor, String rank1title, String rank2title, String rank3title, String rank4title, String rank5title, int capacity, String notice, int guildid) throws SQLException {
        return mapped(m -> m.updateGuild(gP, logo, logoColor, logoBG, logoBGColor, rank1title, rank2title, rank3title, rank4title, rank5title, capacity, notice, guildid));
    }

    public List<StoreRow> lockGuild(int guildid) throws SQLException {
        return mapped(m -> m.lockGuild(guildid));
    }

    public int detachMembers(int guildid) throws SQLException {
        return mapped(m -> m.detachMembers(guildid));
    }

    public int deleteDisbanded(int guildid) throws SQLException {
        return mapped(m -> m.deleteDisbanded(guildid));
    }

    public List<StoreRow> findByName(String name) throws SQLException {
        return mapped(m -> m.findByName(name));
    }

    public int create(int leader, String name, int signature) throws SQLException {
        return mapped(m -> m.create(leader, name, signature));
    }

    public List<StoreRow> findByLeader(int leader) throws SQLException {
        return mapped(m -> m.findByLeader(leader));
    }

    public int attachLeader(int guildid, int id) throws SQLException {
        return mapped(m -> m.attachLeader(guildid, id));
    }

    public List<StoreRow> topGuilds() throws SQLException {
        return mapped(m -> m.topGuilds());
    }

    public int setAlliance(int allianceId, int guildid) throws SQLException {
        return mapped(m -> m.setAlliance(allianceId, guildid));
    }
}
