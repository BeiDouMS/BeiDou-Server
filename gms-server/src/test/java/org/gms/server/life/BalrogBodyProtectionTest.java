package org.gms.server.life;

import org.gms.client.Character;
import org.gms.net.server.coordinator.world.MonsterAggroCoordinator;
import org.gms.server.maps.MapleMap;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.awt.Point;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class BalrogBodyProtectionTest {
    private static final int NORMAL = 105100300, EASY = 105100400;
    private static final int BODY = 8830000, EASY_BODY = 8830007;

    private static MapleMap arena(int id) {
        try (var ignored = mockConstruction(MonsterAggroCoordinator.class)) {
            return new MapleMap(id, 0, 1, 105100100, 1f);
        }
    }

    private static Character player(MapleMap map, int id) {
        var player = mock(Character.class);
        when(player.getId()).thenReturn(id);
        when(player.getMap()).thenReturn(map);
        return player;
    }

    // 保留真实入图、命中、扣血、出图和解封。断开服务器调度、掉落库和脚本回调。
    private static Monster spawn(MapleMap map, int id, long hp, boolean fake) {
        var stats = new MonsterStats();
        stats.setBoss(true);
        stats.setHp(hp);
        var mob = spy(new Monster(id, stats));
        mob.setPosition(new Point(412, 258));
        mob.setMap(map);
        mob.disableDrops();
        doNothing().when(mob).aggroUpdateController();
        doNothing().when(mob).aggroSwitchController(null, false);
        doNothing().when(mob).dispatchMonsterKilled(anyBoolean());
        doReturn(null).when(mob).killBy(any());
        if (fake) map.spawnFakeMonster(mob);
        else map.addMapObject(mob);
        return mob;
    }

    @Test void sealedBodySurvivesFirstClawThenDelayedAreaHitUntilSecondClawReleasesIt() {
        for (int arenaId : new int[]{NORMAL, EASY}) {
            int base = arenaId == NORMAL ? BODY : EASY_BODY;
            var map = arena(arenaId);
            var leader = player(map, 2);
            var other = player(map, 3);
            var body = spawn(map, base, 4_280_000L, true);
            var left = spawn(map, base + 1, 2_640_000L, false);
            var right = spawn(map, base + 2, 3_060_000L, false);
            assertTrue(body.isSealedBalrogBody());
            assertEquals(MonsterHit.NONE, map.hitMonster(other, body, 199_999));
            assertEquals(MonsterHit.applied(2_640_000, true), map.hitMonster(leader, left, Long.MAX_VALUE));
            assertEquals(MonsterHit.NONE, map.hitMonster(leader, body, Long.MAX_VALUE));
            assertEquals(4_280_000L, body.getHp());
            assertTrue(body.getTakenDamageSnapshot().isEmpty());
            assertSame(body, map.getMonsterById(base));
            verify(body, never()).killBy(any());
            verify(body, never()).dispatchMonsterKilled(anyBoolean());
            assertEquals(MonsterHit.applied(3_060_000, true), map.hitMonster(leader, right, Long.MAX_VALUE));

            // 两个模式的脚本均在两爪消失后调用此方法。此前即使爪对象均已摘除，封印仍有效。
            assertEquals(MonsterHit.NONE, map.hitMonster(leader, body, Long.MAX_VALUE));
            map.makeMonsterReal(body);
            assertFalse(body.isSealedBalrogBody());
            var paid = new AtomicLong();
            assertEquals(MonsterHit.applied(4_280_000L, true),
                    map.hitMonsterWithFeedback(leader, body, Long.MAX_VALUE, paid::set));
            assertEquals(4_280_000L, paid.get());
            assertEquals(Map.of(2, 4_280_000L), body.getTakenDamageSnapshot());
            assertNull(map.getMonsterByOid(body.getObjectId()));
            assertEquals(MonsterHit.NONE, map.hitMonster(leader, body, 1L));
            verify(body).killBy(leader);
            verify(body).dispatchMonsterKilled(true);
        }
    }

    @Test void directDamageAndPlayerKillsCannotBypassSealButFieldTeardownStillWorks() {
        for (int arenaId : new int[]{NORMAL, EASY}) {
            var map = arena(arenaId);
            var player = player(map, 2);
            var body = spawn(map, arenaId == NORMAL ? BODY : EASY_BODY, 100, true);
            assertFalse(map.damageMonster(player, body, 100));
            assertEquals(MonsterHit.NONE, map.hitMonster(player, body, 100, true));
            assertEquals(MonsterHit.NONE,
                    map.hitMonsterWithFeedback(player, body, 100, ignored -> fail("premature damage feedback")));
            assertEquals(MonsterHit.NONE, body.hit(player, 100, false, 90));
            assertFalse(body.damage(player, 100, false));
            assertEquals(0L, body.applyAndGetHpDamage(100, false));
            body.applyFakeDamage(player, 100, false);
            body.setHpZero();
            body.addHp(-100);
            map.killMonster(body, player, true);
            map.killMonster(body, player, false, 4);
            assertEquals(100, body.getHp());
            assertTrue(body.getTakenDamageSnapshot().isEmpty());
            assertSame(body, map.getMonsterByOid(body.getObjectId()));
            verify(body, never()).killBy(any());
            verify(body, never()).dispatchMonsterKilled(anyBoolean());
            map.killMonster(body, null, false);
            verify(body).dispatchMonsterKilled(false);
            assertNull(map.getMonsterByOid(body.getObjectId()));
        }
    }

    @Test void onlyTheTwoExactFieldAndFakeTemplatePairsAreProtected() {
        for (int[] pair : new int[][]{{NORMAL, EASY_BODY}, {EASY, BODY}, {NORMAL, BODY + 1},
                {EASY, EASY_BODY + 2}, {NORMAL, 8830006}, {EASY, 8830013}, {240060200, 8810002}}) {
            var map = arena(pair[0]);
            var mob = spawn(map, pair[1], 100, true);
            assertFalse(mob.isSealedBalrogBody());
            assertEquals(20L, mob.applyAndGetHpDamage(20, false));
            assertEquals(80, mob.getHp());
        }
    }
}
