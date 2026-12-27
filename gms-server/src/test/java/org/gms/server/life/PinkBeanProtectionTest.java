package org.gms.server.life;

import org.gms.client.Character;
import org.gms.server.maps.MapleMap;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class PinkBeanProtectionTest {
    @Test void onlySleepingStatuesAndTheSealedBodyIgnorePlayerDamage() {
        var field = mock(MapleMap.class);
        var player = mock(Character.class);
        when(field.getId()).thenReturn(270050100);
        for (int id : new int[]{8820000,8820019,8820020,8820021,8820022,8820023}) {
            var stats = new MonsterStats();
            stats.setHp(1);
            var mob = new Monster(id, stats);
            mob.setMap(field);
            assertTrue(mob.isSealedForDamage());
            assertFalse(mob.damage(player, Long.MAX_VALUE, false));
            mob.applyFakeDamage(player, Long.MAX_VALUE, false);
            mob.addHp(-1);
            assertEquals(0L, mob.applyAndGetHpDamage(100, false));
            assertEquals(1L, mob.getHp());
            assertTrue(mob.getTakenDamageSnapshot().isEmpty());
            mob.setMap(null);
            assertFalse(mob.isSealedForDamage());
        }
        for (int id = 8820001; id <= 8820006; id++) {
            var stats = new MonsterStats();
            stats.setHp(10);
            var mob = new Monster(id, stats);
            mob.setMap(field);
            assertFalse(mob.isSealedForDamage());
            assertEquals(2L, mob.applyAndGetHpDamage(2, false));
        }
    }
}
