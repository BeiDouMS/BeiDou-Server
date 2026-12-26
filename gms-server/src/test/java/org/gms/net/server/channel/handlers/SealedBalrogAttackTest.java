package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.constants.skills.Paladin;
import org.gms.server.life.Monster;
import org.gms.server.maps.MapleMap;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.gms.net.server.channel.handlers.AbstractDealDamageHandler.*;

class SealedBalrogAttackTest {
    @Test
    void unlockingInTheSameCastDoesNotRestoreTheBlockedTarget() {
        for (int field : new int[]{105100300, 105100400}) {
            MapleMap map = mock(MapleMap.class);
            Monster body = mock(Monster.class);
            when(map.getId()).thenReturn(field);
            when(map.getMonsterByOid(8)).thenReturn(body);
            when(body.isSealedBalrogBody()).thenReturn(true);
            AttackInfo attack = new AttackInfo();
            attack.allDamage = new LinkedHashMap<>();
            attack.allDamage.put(11, List.of(29L));
            attack.allDamage.put(9, List.of(13L));
            attack.allDamage.put(8, List.of(12L, -23L));
            attack.allDamage.put(50, null);
            attack.freezeSealedTargets(map);
            when(body.isSealedBalrogBody()).thenReturn(false);
            attack.freezeSealedTargets(map);
            assertTrue(attack.sealedAtCast(8));
            assertEquals(List.of(0L, 0L), attack.allDamage.get(8));
            assertEquals(List.of(29L), attack.allDamage.get(11));
            assertEquals(List.of(13L), attack.allDamage.get(9));
            assertNull(attack.allDamage.get(50));
            AttackInfo next = new AttackInfo();
            next.allDamage = new LinkedHashMap<>();
            next.allDamage.put(8, List.of(12L));
            next.freezeSealedTargets(map);
            assertFalse(next.sealedAtCast(8));
            assertEquals(List.of(12L), next.allDamage.get(8));
        }
    }

    @Test
    void delayedHitRechecksProtectionBeforeSendingDamage() {
        Character player = mock(Character.class);
        Monster body = mock(Monster.class);
        MapleMap map = mock(MapleMap.class);
        when(player.isAlive()).thenReturn(true);
        when(player.getMap()).thenReturn(map);
        when(map.getCharacterById(0)).thenReturn(player);
        when(body.getObjectId()).thenReturn(8);
        when(map.getMonsterByOid(8)).thenReturn(body);
        when(body.isAlive()).thenReturn(true);
        when(body.isSealedBalrogBody()).thenReturn(true);
        landDelayed(player, map, Paladin.HEAVENS_HAMMER, List.of(new PendingVHit(body, 900)));
        verify(body).isSealedBalrogBody();
        verify(body, never()).getPosition();
        verify(map, never()).hitMonster(eq(player), eq(body), anyLong());
        verify(player, never()).dptOnDamage(anyInt(), anyLong());
    }
}
