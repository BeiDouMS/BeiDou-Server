package org.gms.net.server.guild;

import org.apache.ibatis.session.Configuration;
import org.gms.dao.mapper.persistence.GuildDataMapper;
import org.gms.dao.mapper.persistence.AllianceDataMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GuildStatementsTest {
    private static String bound(Class<?> mapper, String id) {
        var config = new Configuration();
        config.addMapper(mapper);
        return config.getMappedStatement(mapper.getName() + "." + id).getBoundSql(null).getSql().trim();
    }

    @Test void guildIdAndAllRankTitlesAreBound() {
        assertEquals("SELECT * FROM guilds WHERE guildid = ?", bound(GuildDataMapper.class, "findById"));
        String save = bound(GuildDataMapper.class, "updateGuild");
        assertEquals(13, save.chars().filter(c -> c == '?').count());
        for (int rank = 1; rank <= 5; rank++) {
            assertTrue(save.contains("rank" + rank + "title = ?"));
        }
        assertTrue(bound(GuildDataMapper.class, "lockGuild").endsWith("FOR UPDATE"));
    }

    @Test void fixedAllianceColumnsPreserveUnchangedTitlesAndLockOrder() {
        String sql = bound(AllianceDataMapper.class, "updateTitles");
        assertEquals(11, sql.chars().filter(c -> c == '?').count());
        for (int rank = 1; rank <= 5; rank++) {
            assertTrue(sql.contains("rank" + rank + " = IF(?, ?, rank" + rank + ")"));
        }
        assertTrue(sql.endsWith("WHERE id = ?"));
        assertTrue(bound(AllianceDataMapper.class, "lockFoundingGuilds").contains("ORDER BY g.guildid FOR UPDATE"));
        assertTrue(bound(AllianceDataMapper.class, "increaseCapacity").contains("capacity < ?"));
    }
}
