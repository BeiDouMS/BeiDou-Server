package org.gms.server.mobvac;

import org.gms.net.server.coordinator.world.MonsterAggroCoordinator;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterStats;
import org.gms.server.maps.Foothold;
import org.gms.server.maps.FootholdTree;
import org.gms.server.maps.GenericPortal;
import org.gms.server.maps.MapleMap;
import org.junit.jupiter.api.Test;

import java.awt.Point;
import java.util.Map;

import static org.gms.server.mobvac.MobVacMapValidator.standingAnchor;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mockConstruction;

/** 无数据库、无资源加载。使用真实地图脚点树与权限期限算法。 */
class MobVacAnchorTest {
    private static FootholdTree field() {
        FootholdTree tree = new FootholdTree(new Point(-500, -500), new Point(500, 500));
        tree.insert(new Foothold(new Point(-200, 100), new Point(-10, 100), 1));
        tree.insert(new Foothold(new Point(0, 100), new Point(100, 125), 2));
        tree.insert(new Foothold(new Point(0, 300), new Point(100, 300), 3));
        tree.insert(new Foothold(new Point(-100, 80), new Point(-100, 105), 4));
        return tree;
    }

    @Test
    void anchorsUnderFeetWithoutFacingOffsetOrEdgePadding() {
        FootholdTree tree = field();
        for (int x : new int[]{-200, -199, -182, -11, -10}) {
            var right = standingAnchor(tree, new Point(x, 100), 4);
            assertNotNull(right);
            assertEquals(x, right.x());
            assertEquals(100, right.y());
            assertEquals(1, right.fhId());
            assertEquals(right, standingAnchor(tree, new Point(x, 100), 5));
        }
        var slope = standingAnchor(tree, new Point(43, 111), 8);
        assertNotNull(slope);
        assertEquals(43, slope.x());
        assertEquals(111, slope.y());
        assertEquals(2, slope.fhId());
        assertEquals(slope, standingAnchor(tree, new Point(43, 112), 9));
        assertEquals(3, standingAnchor(tree, new Point(43, 300), 4).fhId());
    }

    @Test
    void rejectsAirRopeLadderWallInvalidAndUnrepresentablePositions() {
        FootholdTree tree = field();
        for (int pose : new int[]{6, 7, 10, 12, 14, 15, 16, 17, 18, 20}) {
            assertNull(standingAnchor(tree, new Point(-50, 100), pose));
        }
        assertNotNull(standingAnchor(tree, new Point(-50, 96), 4));
        assertNull(standingAnchor(tree, new Point(-50, 95), 4));
        assertNull(standingAnchor(tree, new Point(-100, 100), 4));
        assertNull(standingAnchor(tree, new Point(-5, 100), 4));
        assertNull(standingAnchor(tree, new Point(40, 160), 4));
        assertNull(standingAnchor(tree, new Point(65536, 100), 4));
        assertNull(standingAnchor(null, new Point(), 4));
        assertNull(standingAnchor(tree, null, 4));
    }

    private static MobVacPolicyEngine.Decision decision(int minutes, long end) {
        return new MobVacPolicyEngine.Decision(true, MobVacPolicyEngine.Code.ALLOW,
                "GLOBAL", minutes, end, 0, "");
    }

    @Test
    void sameAndNewPointDoNotRefreshAnOrbOrMutateThePreviousAnchor() {
        FootholdTree tree = field();
        MobVacSession old = MobVacSession.builder().mapId(104040000).ownerCharId(7)
                .anchorX(-50).anchorY(100).anchorFh(1).startedAtMs(1000).expireAtMs(61000)
                .lastActivityAtMs(2000).build();
        var same = old.relocated(standingAnchor(tree, old.anchorPoint(), 4), decision(1, 0), 80, 15000);
        assertNotNull(same);
        assertNotSame(old, same);
        assertEquals(old.anchorPoint(), same.anchorPoint());
        assertEquals(61000, same.getExpireAtMs());
        var next = same.relocated(standingAnchor(tree, new Point(43, 111), 4), decision(0, 0), 80, 58000);
        assertNotNull(next);
        assertNotSame(same, next);
        assertEquals(new Point(-50, 100), old.anchorPoint());
        assertEquals(7, next.getOwnerCharId());
        assertEquals(old.getMapId(), next.getMapId());
        assertEquals(2, next.getAnchorFh());
        assertEquals(1000, next.getStartedAtMs());
        assertEquals(2000, next.getLastActivityAtMs());
        assertEquals(61000, next.getExpireAtMs());
        assertEquals(3, next.remainingSeconds(58000));
        for (int i = 0; i < 128; i++) {
            Point respawn = next.anchorPoint();
            assertEquals(new Point(43, 111), respawn);
            respawn.translate(i, -i);
        }
    }

    @Test
    void expiredOrRevokedOrbCannotBeRelocatedAndAnEarlierDeadlineWins() {
        var anchor = standingAnchor(field(), new Point(-50, 100), 4);
        var old = MobVacSession.builder().startedAtMs(1000).expireAtMs(121000).build();
        assertNull(old.relocated(anchor, decision(0, 0), 80, 121000));
        assertNull(old.relocated(anchor, decision(1, 0), 80, 61000));
        assertNull(old.relocated(null, decision(1, 0), 80, 2000));
        var deny = new MobVacPolicyEngine.Decision(false, MobVacPolicyEngine.Code.DENY_BLACKLIST,
                "CHAR_DENY", 0, 0, 0, "");
        assertNull(old.relocated(anchor, deny, 80, 2000));
        assertEquals(61000, old.relocated(anchor, decision(1, 0), 80, 60000).getExpireAtMs());
        assertEquals(81000, old.relocated(anchor, decision(0, 81000), 80, 60000).getExpireAtMs());
        assertEquals(121000, old.getExpireAtMs());
        var unlimited = MobVacSession.builder().startedAtMs(1000).build();
        assertEquals(-1, unlimited.relocated(anchor, decision(0, 0), 80, 100000).remainingSeconds(100000));
    }

    private static MapleMap offlineMap() {
        // 只隔离仇恨协调器构造时对正式服时钟的依赖，不启动 Spring 或计时器。
        try (var ignored = mockConstruction(MonsterAggroCoordinator.class)) {
            return new MapleMap(104040000, 1234, 42, 104040000, 1);
        }
    }

    @Test
    void portalAndSpawnPointStillProtectTheConfiguredRadius() {
        MapleMap map = offlineMap();
        GenericPortal portal = new GenericPortal(2);
        portal.setPosition(new Point(0, 100));
        portal.setTargetMapId(104040001);
        portal.setName("east");
        map.addPortal(portal);
        assertTrue(MobVacMapValidator.isTooCloseToPortal(map, new Point(179, 100), 180));
        assertFalse(MobVacMapValidator.isTooCloseToPortal(map, new Point(180, 100), 180));
        portal.setTargetMapId(999999999);
        assertFalse(MobVacMapValidator.isTooCloseToPortal(map, new Point(1, 100), 180));
        portal.setName("sp");
        assertTrue(MobVacMapValidator.isTooCloseToPortal(map, new Point(179, 100), 180));
        assertFalse(MobVacMapValidator.isTooCloseToPortal(map, new Point(179, 100), 150));
    }

    private static Monster monster(int id, boolean mobile) {
        MonsterStats stats = new MonsterStats();
        stats.setHp(50);
        if (mobile) stats.setAnimationTime("move", 100);
        Monster mob = new Monster(id, stats);
        mob.setPosition(new Point(10, 300));
        mob.setFh(3);
        return mob;
    }

    @Test
    @SuppressWarnings("unchecked")
    void respawnAndMovementUseCurrentAnchorOnlyForEligibleResidentObjects() throws Exception {
        MapleMap map = offlineMap();
        MapleMap instance = offlineMap();
        MobVacSession old = MobVacSession.builder().worldId(1234).channelId(42).mapId(map.getId())
                .anchorX(-50).anchorY(100).anchorFh(1).build();
        old.bind(map, null);
        // 单测仅注入离线场次，地图、怪物、名单、移动回包和复活校正走真实路径。
        var field = MobVacManager.class.getDeclaredField("activeSessions");
        field.setAccessible(true);
        var sessions = (Map<String, MobVacSession>) field.get(null);
        String key = "1234:42:104040000";
        assertNull(sessions.putIfAbsent(key, old));
        MobVacSession next = null;
        try {
            Monster first = monster(100100, true);
            map.addMapObject(first);
            assertNull(MobVacManager.getSession(instance));
            assertTrue(MobVacManager.pinMovement(map, first));
            assertEquals(old.anchorPoint(), first.getPosition());
            assertEquals(1, first.getFh());
            next = old.relocated(standingAnchor(field(), new Point(43, 111), 4), decision(0, 0), 80, 1000);
            assertTrue(sessions.replace(key, old, next));
            assertEquals(0, MobVacManager.eligibleOids(map, old).length);
            assertTrue(MobVacManager.pinMovement(map, first));
            assertEquals(next.anchorPoint(), first.getPosition());
            assertEquals(2, first.getFh());
            assertEquals(0, first.getVacGraceUntilMs());
            first.setHpZero();
            assertFalse(MobVacManager.pinMovement(map, first));
            Monster fresh = monster(100100, true);
            MobVacManager.redirectSpawnedMonster(map, fresh);
            assertEquals(next.anchorPoint(), fresh.getPosition());
            assertEquals(2, fresh.getFh());
            map.addMapObject(fresh);
            Monster stale = monster(100100, true);
            stale.setObjectId(fresh.getObjectId());
            assertFalse(MobVacManager.pinMovement(map, stale));
            Monster boss = monster(100100, true);
            boss.setBoss(true);
            Monster elite = monster(100100, true);
            elite.setElite(true);
            Monster friendly = monster(100100, true);
            friendly.getStats().setFriendly(true);
            Monster fake = monster(100100, true);
            fake.setFake(true);
            Monster dormant = monster(100100, true);
            dormant.setSpawnEffect(-3);
            for (Monster excluded : new Monster[]{boss, elite, friendly, fake, dormant,
                    monster(100100, false), monster(MobVacMapValidator.REINCARNATION_MOB_ID, true)}) {
                map.addMapObject(excluded);
                MobVacManager.redirectSpawnedMonster(map, excluded);
                assertFalse(MobVacManager.pinMovement(map, excluded));
                assertEquals(new Point(10, 300), excluded.getPosition());
                assertEquals(3, excluded.getFh());
            }
            assertArrayEquals(new int[]{fresh.getObjectId()}, MobVacManager.eligibleOids(map, next));
            next.setExpireAtMs(1);
            assertFalse(MobVacManager.pinMovement(map, fresh));
        } finally {
            sessions.remove(key, old);
            if (next != null) sessions.remove(key, next);
        }
    }
}
