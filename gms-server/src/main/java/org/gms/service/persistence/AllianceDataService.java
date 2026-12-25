package org.gms.service.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import org.gms.dao.mapper.persistence.AllianceDataMapper;
import org.gms.dao.model.GeneratedId;
import org.gms.dao.model.StoreRow;
import org.gms.util.DatabaseConnection;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class AllianceDataService extends MapperService<AllianceDataMapper> {
    @Autowired
    public AllianceDataService(AllianceDataMapper mapper) {
        super(AllianceDataMapper.class, mapper);
    }

    private AllianceDataService(Connection connection, boolean owned) {
        super(AllianceDataMapper.class, connection, owned);
    }

    public static AllianceDataService open() throws SQLException {
        return new AllianceDataService(DatabaseConnection.getConnection(), true);
    }

    public static AllianceDataService using(Connection connection) {
        return new AllianceDataService(connection, false);
    }

    public List<StoreRow> findByName(String name) throws SQLException {
        return mapped(m -> m.findByName(name));
    }

    public int create(String value1, int value2, String name, GeneratedId generated) throws SQLException {
        return mapped(m -> m.create(value1, value2, name, generated));
    }

    public List<StoreRow> lockFoundingGuilds(int value1, int value2) throws SQLException {
        return mapped(m -> m.lockFoundingGuilds(value1, value2));
    }

    public int clearFoundingMemberships(int value1, int value2) throws SQLException {
        return mapped(m -> m.clearFoundingMemberships(value1, value2));
    }

    public int attachFoundingGuilds(int allianceId, int value2, int value3) throws SQLException {
        return mapped(m -> m.attachFoundingGuilds(allianceId, value2, value3));
    }

    public int insertFoundingMembers(int allianceid, int guildid, int value3, int value4) throws SQLException {
        return mapped(m -> m.insertFoundingMembers(allianceid, guildid, value3, value4));
    }

    public int assignFoundingRanks(int value1, int value2, int value3, int value4) throws SQLException {
        return mapped(m -> m.assignFoundingRanks(value1, value2, value3, value4));
    }

    public List<StoreRow> findById(int id) throws SQLException {
        return mapped(m -> m.findById(id));
    }

    public List<StoreRow> guildIds(int allianceid) throws SQLException {
        return mapped(m -> m.guildIds(allianceid));
    }

    public int updateTitles(boolean value1, String value2, boolean value3, String value4, boolean value5, String value6, boolean value7, String value8, boolean value9, String value10, int id) throws SQLException {
        return mapped(m -> m.updateTitles(value1, value2, value3, value4, value5, value6, value7, value8, value9, value10, id));
    }

    public int updateNotice(String notice, int id) throws SQLException {
        return mapped(m -> m.updateNotice(notice, id));
    }

    public List<StoreRow> lockAlliance(int id) throws SQLException {
        return mapped(m -> m.lockAlliance(id));
    }

    public List<StoreRow> lockLeader(int allianceId) throws SQLException {
        return mapped(m -> m.lockLeader(allianceId));
    }

    public int demoteLeader(int id, int guildid) throws SQLException {
        return mapped(m -> m.demoteLeader(id, guildid));
    }

    public int promoteLeader(int id, int guildid, int allianceId) throws SQLException {
        return mapped(m -> m.promoteLeader(id, guildid, allianceId));
    }

    public List<StoreRow> exists(int id) throws SQLException {
        return mapped(m -> m.exists(id));
    }

    public List<StoreRow> lockCapacity(int id) throws SQLException {
        return mapped(m -> m.lockCapacity(id));
    }

    public List<StoreRow> countGuilds(int allianceid) throws SQLException {
        return mapped(m -> m.countGuilds(allianceid));
    }

    public int attachGuild(int allianceId, int guildid, int leader) throws SQLException {
        return mapped(m -> m.attachGuild(allianceId, guildid, leader));
    }

    public int clearGuildMembership(int guildid) throws SQLException {
        return mapped(m -> m.clearGuildMembership(guildid));
    }

    public int insertMembership(int allianceid, int guildid) throws SQLException {
        return mapped(m -> m.insertMembership(allianceid, guildid));
    }

    public int assignGuildRanks(int id, int guildid, int id3) throws SQLException {
        return mapped(m -> m.assignGuildRanks(id, guildid, id3));
    }

    public int detachGuild(int guildid, int allianceId) throws SQLException {
        return mapped(m -> m.detachGuild(guildid, allianceId));
    }

    public int deleteMembership(int allianceid, int guildid) throws SQLException {
        return mapped(m -> m.deleteMembership(allianceid, guildid));
    }

    public int resetGuildRanks(int guildid) throws SQLException {
        return mapped(m -> m.resetGuildRanks(guildid));
    }

    public int resetOtherRanks(int allianceId, int guildid) throws SQLException {
        return mapped(m -> m.resetOtherRanks(allianceId, guildid));
    }

    public int detachAll(int allianceId) throws SQLException {
        return mapped(m -> m.detachAll(allianceId));
    }

    public int deleteMemberships(int allianceid) throws SQLException {
        return mapped(m -> m.deleteMemberships(allianceid));
    }

    public int deleteAlliance(int id) throws SQLException {
        return mapped(m -> m.deleteAlliance(id));
    }

    public int clearGuildMembers(int guildid) throws SQLException {
        return mapped(m -> m.clearGuildMembers(guildid));
    }

    public int deleteGuild(int guildid) throws SQLException {
        return mapped(m -> m.deleteGuild(guildid));
    }

    public int resetAllRanks(int allianceId) throws SQLException {
        return mapped(m -> m.resetAllRanks(allianceId));
    }

    public int increaseCapacity(int capacity, int id, int capacity3, int capacity4) throws SQLException {
        return mapped(m -> m.increaseCapacity(capacity, id, capacity3, capacity4));
    }

    public int updateMeso(long meso, int id) throws SQLException {
        return mapped(m -> m.updateMeso(meso, id));
    }

    public List<StoreRow> findLeaderGuild(int allianceId) throws SQLException {
        return mapped(m -> m.findLeaderGuild(allianceId));
    }
}
