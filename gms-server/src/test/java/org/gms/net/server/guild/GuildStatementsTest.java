package org.gms.net.server.guild;

import org.gms.dao.JdbcStatements;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GuildStatementsTest {
    @Test void guildIdAndAllRankTitlesAreBound() {
        assertEquals("SELECT * FROM guilds WHERE guildid = ?", JdbcStatements.sql(Guild.class, "findById"));
        String save = JdbcStatements.sql(Guild.class, "updateGuild");
        assertEquals(13, save.chars().filter(c -> c == '?').count());
        for (int rank = 1; rank <= 5; rank++) {
            assertTrue(save.contains("rank" + rank + "title = ?"));
        }
        assertTrue(JdbcStatements.sql(Guild.class, "lockGuild").endsWith("FOR UPDATE"));
    }

    @Test void fixedAllianceColumnsPreserveUnchangedTitlesAndLockOrder() {
        String sql = JdbcStatements.sql(Alliance.class, "updateTitles");
        assertEquals(11, sql.chars().filter(c -> c == '?').count());
        for (int rank = 1; rank <= 5; rank++) {
            assertTrue(sql.contains("rank" + rank + " = IF(?, ?, rank" + rank + ")"));
        }
        assertTrue(sql.endsWith("WHERE id = ?"));
        assertTrue(JdbcStatements.sql(Alliance.class, "lockFoundingGuilds").contains("ORDER BY g.guildid FOR UPDATE"));
        assertTrue(JdbcStatements.sql(Alliance.class, "increaseCapacity").contains("capacity < ?"));
    }
}
