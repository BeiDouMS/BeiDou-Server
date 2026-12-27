package org.gms.server.maps;

import org.gms.client.Character;
import org.gms.server.life.MonsterDropEntry;
import org.gms.server.life.MonsterInformationProvider;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.BeforeAll;
import org.gms.dao.BorrowedMapper;
import org.gms.util.DatabaseConnection;
import java.sql.Connection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class NightMarketDropsTest {
    @BeforeAll static void dropContext() throws Exception {
        try (var db = mockStatic(DatabaseConnection.class);
             var rows = mockStatic(BorrowedMapper.class, call -> List.of())) {
            var connection = mock(Connection.class);
            db.when(DatabaseConnection::getConnection).thenReturn(connection);
            Class.forName(MonsterInformationProvider.class.getName());
        }
    }
    private final Character player = mock(Character.class);
    private final MonsterInformationProvider source = mock(MonsterInformationProvider.class);
    private final List<MonsterDropEntry> pool = List.of(new MonsterDropEntry(0, 1000, 1, 5, (short)0));

    private void prepare(int quest, int map, int item) {
        when(player.getMapId()).thenReturn(map);
        when(player.isAlive()).thenReturn(true);
        when(player.getQuestStatus(quest)).thenReturn((byte) 1);
        when(source.hasNoDropSource(map, item, 9410004, 9410784)).thenReturn(true);
    }

    private List<MonsterDropEntry> roll(int field) {
        return NightMarketDrops.forRider(player, field, 0, pool, source);
    }

    @Test void oneHelmetUntilHundredPreservesNativeTable() {
        prepare(8604, 740010300, 4000202);
        when(player.getItemQuantity(4000202, false)).thenReturn(99, 100);
        var rows = roll(740010300);
        assertEquals(2, rows.size());
        assertSame(pool.get(0), rows.get(0));
        assertEquals(4000202, rows.get(1).itemId);
        assertEquals(8604, rows.get(1).questid);
        assertEquals(1, rows.get(1).Maximum);
        assertSame(pool, roll(740010300));
        assertEquals(1, pool.size());
    }

    @Test void onePhoneAndNoSecondCopy() {
        prepare(8605, 740010400, 4031296);
        when(player.getItemQuantity(4031296, false)).thenReturn(0, 1);
        var row = roll(740010400).get(1);
        assertEquals(4031296, row.itemId);
        assertEquals(8605, row.questid);
        assertSame(pool, roll(740010400));
    }

    @Test void configuredOrUnconfirmedSourceKeepsOriginalRate() {
        prepare(8605, 740010400, 4031296);
        when(source.hasNoDropSource(740010400, 4031296, 9410004, 9410784)).thenReturn(false);
        assertSame(pool, roll(740010400));
        var configured = List.of(new MonsterDropEntry(4031296, 123, 1, 1, (short)8605));
        assertSame(configured, NightMarketDrops.forRider(player, 740010400, 0, configured, source));
    }

    @Test void noLeaksToOtherMapsInvalidStatesOrDisabledDrops() {
        prepare(8604, 740010300, 4000202);
        assertSame(pool, roll(740010400));
        assertSame(pool, NightMarketDrops.forRider(player, 740010300, (int)FieldLimit.DROP_LIMIT.getValue(), pool, source));
        when(player.getMapId()).thenReturn(741020100);
        assertSame(pool, roll(741020100));
        when(player.getMapId()).thenReturn(740010300);
        when(player.getQuestStatus(8605)).thenReturn((byte) 1);
        assertSame(pool, roll(740010300));
        when(player.getQuestStatus(8604)).thenReturn((byte) 2);
        when(player.getQuestStatus(8605)).thenReturn((byte) 0);
        assertSame(pool, roll(740010300));
        verifyNoInteractions(source);
    }
}
