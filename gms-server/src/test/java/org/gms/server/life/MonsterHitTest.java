package org.gms.server.life;

import org.gms.client.Character;
import org.gms.server.life.LifeFactory.selfDestruction;
import org.gms.server.maps.MapleMap;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class MonsterHitTest {
    private final MapleMap map = mock(MapleMap.class);
    private final AtomicInteger killedBy = new AtomicInteger();
    private final AtomicInteger deaths = new AtomicInteger();

    private Character player(int cid) {
        Character owner = mock(Character.class);
        when(owner.getId()).thenReturn(cid);
        when(owner.getMap()).thenReturn(map);
        return owner;
    }

    private java.util.Map<Integer, Long> atKill;

    private Monster target(int hp) {
        MonsterStats stats = new MonsterStats();
        stats.setHp(hp);
        Monster mob = new Monster(100100, stats) {
            @Override public void broadcastMobHpBar(Character owner) {}
        };
        mob.setMap(map);
        mob.setObjectId(901);
        when(map.getMonsterByOid(901)).thenReturn(mob);
        doCallRealMethod().when(map).hitMonster(any(), eq(mob), anyLong());
        doCallRealMethod().when(map).hitMonster(any(), eq(mob), anyLong(), anyBoolean());
        doCallRealMethod().when(map).damageMonster(any(), eq(mob), anyLong());
        doAnswer(call -> {
            atKill = mob.getTakenDamageSnapshot();
            deaths.incrementAndGet();
            killedBy.set(call.<Character>getArgument(1).getId());
            mob.disposeMapObject();
            return null;
        }).when(map).killMonster(eq(mob), any(), eq(true));
        return mob;
    }

    @Test void simultaneousLethalHitsSumToExactlyOneLifeAndOneKiller() throws Exception {
        Monster mob = target(13);
        int threads = 10;
        var ready = new CyclicBarrier(threads);
        var receipts = new ArrayList<Future<MonsterHit>>();
        try (var pool = Executors.newFixedThreadPool(threads)) {
            for (int i = 1; i <= threads; i++) {
                Character owner = player(i);
                receipts.add(pool.submit(() -> {
                    ready.await(45, TimeUnit.SECONDS);
                    return map.hitMonster(owner, mob, 5);
                }));
            }
            long sum = 0;
            int last = 0;
            var byOwner = new HashMap<Integer, Long>();
            for (int i = 0; i < receipts.size(); i++) {
                var r = receipts.get(i).get(60, TimeUnit.SECONDS);
                sum += r.damage();
                if (r.damage() > 0) byOwner.put(i + 1, r.damage());
                if (r.killed()) {
                    assertEquals(3, r.damage());
                    assertEquals(i + 1, killedBy.get());
                    last++;
                }
            }
            assertEquals(13, sum);
            assertEquals(1, last);
            assertEquals(1, deaths.get());
            assertEquals(byOwner, mob.getTakenDamageSnapshot());
            assertEquals(3, byOwner.size());
            assertEquals(MonsterHit.NONE, map.hitMonster(player(92), mob, 123));
        }
    }

    @Test void reentrantListenerCannotStealTheInnerKillingBlow() {
        Monster mob = target(8);
        Character first = player(1);
        Character other = player(2);
        MonsterListener listener = mock(MonsterListener.class);
        doAnswer(call -> {
            assertEquals(MonsterHit.applied(5, true), map.hitMonster(other, mob, 500));
            return null;
        }).when(listener).monsterDamaged(first, 3);
        mob.addListener(listener);
        assertEquals(MonsterHit.applied(3, false), map.hitMonster(first, mob, 3));
        assertEquals(2, killedBy.get());
        assertEquals(1, deaths.get());
        assertEquals(java.util.Map.of(1, 3L, 2, 5L), atKill);
        assertEquals(3L, mob.getTakenDamageSnapshot().get(1));
        assertEquals(5L, mob.getTakenDamageSnapshot().get(2));
    }

    @Test void delayedLeaveOneAndConcurrentFinisherClampAtTheDebitPoint() {
        Monster mob = target(12);
        Character first = player(1);
        Character other = player(2);
        assertEquals(9, map.hitMonster(first, mob, 9).damage());
        assertEquals(MonsterHit.applied(2, false), map.hitMonster(other, mob, 11, true));
        assertEquals(MonsterHit.BLOCKED, map.hitMonster(other, mob, 11, true));
        assertEquals(1, mob.getHp());
        assertEquals(MonsterHit.applied(1, true), map.hitMonster(first, mob, Long.MAX_VALUE));
        assertEquals(10L, mob.getTakenDamageSnapshot().get(1));
        assertEquals(2L, mob.getTakenDamageSnapshot().get(2));
    }

    @Test void selfDestructionReservesDeathButDoesNotChargeResidualHpToTheAttacker() {
        Monster mob = target(20);
        Character first = player(1);
        mob.getStats().setSelfDestruction(new selfDestruction((byte) 4, 0, 5));
        assertEquals(MonsterHit.applied(15, true), map.hitMonster(first, mob, 15));
        assertEquals(MonsterHit.NONE, map.hitMonster(player(2), mob, 2));
        assertEquals(15L, mob.getTakenDamageSnapshot().get(1));
        verify(map).killMonster(mob, first, true, 4);
    }

    @Test void legacyBooleanAndMissKeepTheirMeaning() {
        Monster mob = target(10);
        Character first = player(1);
        assertTrue(map.damageMonster(first, mob, 0));
        assertTrue(mob.getTakenDamageSnapshot().isEmpty());
        assertTrue(map.damageMonster(first, mob, 1));
        assertFalse(mob.damage(first, 2, false));
        assertTrue(map.damageMonster(first, mob, 20));
        assertFalse(map.damageMonster(first, mob, 1));
        assertEquals(1, deaths.get());
    }
}
