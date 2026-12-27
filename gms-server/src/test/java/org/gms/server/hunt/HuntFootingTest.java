package org.gms.server.hunt;

import org.gms.server.maps.Foothold;
import org.gms.server.maps.FootholdTree;
import org.junit.jupiter.api.Test;

import java.awt.Point;

import static org.gms.server.hunt.HuntRules.*;
import static org.junit.jupiter.api.Assertions.*;

/** 使用真实 FootholdTree，地形仅由当前测试构造。 */
class HuntFootingTest {
    private static final Ground MAGNET = new Ground(10, 0, 1);

    private static Foothold floor(int id, int left, int y1, int right, int y2, int prev, int next) {
        Foothold floor = new Foothold(new Point(left, y1), new Point(right, y2), id);
        floor.setPrev(prev);
        floor.setNext(next);
        return floor;
    }

    private static FootholdTree tree(Foothold... floors) {
        FootholdTree tree = new FootholdTree(new Point(-500, -500), new Point(500, 500));
        for (Foothold floor : floors) tree.insert(floor);
        return tree;
    }

    private static FootholdTree flat() {
        return tree(floor(1, -300, 0, 300, 0, 0, 0));
    }

    private static boolean check(Lease lease, FootholdTree tree, int x, int y, boolean running, long tick) {
        return HuntFooting.allows(lease, tree, new Point(x, y), MAGNET, 60, 80, p -> false, running, tick);
    }

    private static Lease begin(FootholdTree tree) {
        Lease lease = new Lease(0, 0, 30);
        assertTrue(check(lease, tree, 0, 0, false, 0));
        return lease;
    }

    @Test
    void groundedAdmissionAllowsImmediatePostActivationHitWithoutMovingHome() {
        FootholdTree tree = flat();
        Lease lease = new Lease(0, 0, 30);
        assertFalse(check(lease, tree, 0, 0, true, 0));
        assertFalse(check(lease, tree, 0, -5, false, 0));
        assertNull(lease.home);
        assertTrue(check(lease, tree, 0, 0, false, 0));
        assertTrue(check(lease, tree, 42, -21, true, 1));
        assertEquals(1, lease.airborneSince);
        assertEquals(new Ground(0, 0, 1), lease.home);
        assertFalse(check(lease, tree, 97, 0, true, 2));
        assertTrue(check(lease, tree, 12, 0, true, 3));
        assertFalse(HuntFooting.allows(lease, tree, new Point(0, 0), new Ground(-10, 0, 1),
                60, 80, p -> false, true, 4));
        assertEquals(MAGNET, lease.anchor);
    }

    @Test
    void horizontalLimitsAreRelativeToHomeEvenWhenKnockedAwayFromMagnet() {
        FootholdTree tree = flat();
        for (int side : new int[]{-1, 1}) {
            Ground anchor = new Ground(60 * side, 0, 1);
            Lease lease = new Lease(0, 0, 0);
            assertTrue(HuntFooting.allows(lease, tree, new Point(), anchor, 60, 80, p -> false, false, 0));
            for (int i : new int[]{-96, -48, 0, 25, 96, 0}) {
                assertTrue(HuntFooting.allows(lease, tree, new Point(i, 0), anchor, 60, 80, p -> false, true, 12));
            }
            assertFalse(HuntFooting.allows(lease, tree, new Point(97 * side, 0), anchor, 60, 80, p -> false, true, 13));
            assertFalse(HuntFooting.allows(lease, tree, new Point(-97 * side, 0), anchor, 60, 80, p -> false, true, 13));
            assertEquals(new Ground(0, 0, 1), lease.home);
        }
    }

    @Test
    void continuousAirborneHitsDoNotRenewTheGraceWindow() {
        FootholdTree tree = flat();
        Lease lease = begin(tree);
        assertFalse(check(lease, tree, 0, -81, true, 10));
        assertTrue(check(lease, tree, 0, -80, true, 10));
        lease.pulse(650);
        assertTrue(check(lease, tree, 46, -12, true, 650));
        assertTrue(check(lease, tree, -36, -30, true, 1509));
        assertFalse(check(lease, tree, -36, -30, true, 1510));
        assertFalse(check(lease, tree, -36, 0, true, 1510));
        assertEquals(1_800_000, lease.end());

        Lease landed = begin(tree);
        assertTrue(check(landed, tree, -53, -22, true, 0));
        assertTrue(check(landed, tree, -51, 0, true, 500));
        assertTrue(check(landed, tree, 12, -22, true, 1_510));
        assertTrue(check(landed, tree, 12, -22, true, 3_009));
        assertFalse(check(landed, tree, 12, 0, true, 3_010));
    }

    @Test
    void roundedSlopeHeightAndOneFootPixelDoNotSelectALowerPlatform() {
        FootholdTree tree = tree(floor(1, 0, 0, 100, 60, 0, 0), floor(2, 0, 50, 100, 110, 0, 0));
        Lease lease = new Lease(0, 0, 0);
        Ground magnet = new Ground(41, 25, 1);
        assertTrue(HuntFooting.allows(lease, tree, new Point(1, 1), magnet, 60, 80, p -> false, false, 0));
        assertTrue(HuntFooting.allows(lease, tree, new Point(11, 8), magnet, 60, 80, p -> false, true, 1));
        assertFalse(HuntFooting.allows(lease, tree, new Point(11, 57), magnet, 60, 80, p -> false, true, 2));
    }

    @Test
    void linkedSlopesPermitAdjacentLandingsAndReturnToTheOriginalSegment() {
        FootholdTree tree = tree(floor(1, -24, 0, 24, 0, 2, 3),
                floor(2, -88, 64, -24, 0, 0, 1),
                floor(3, 24, 0, 56, -16, 1, 4),
                floor(4, 56, -16, 106, -16, 3, 0));
        Lease lease = begin(tree);
        assertTrue(check(lease, tree, -88, 64, true, 10));
        assertTrue(check(lease, tree, -24, 0, true, 50));
        assertTrue(check(lease, tree, 37, -26, true, 100));
        assertTrue(check(lease, tree, 80, -16, true, 200));
        assertTrue(check(lease, tree, 55, -15, true, 240));
        assertTrue(check(lease, tree, 0, 0, true, 300));
        FootholdTree steep = tree(floor(1, -24, 0, 24, 0, 0, 2), floor(2, 24, 0, 100, 76, 1, 0));
        assertFalse(check(begin(steep), steep, 89, 65, true, 1));
    }

    @Test
    void missingLinksGapsWallsAndOtherPlatformsCannotUseGrace() {
        Foothold home = floor(1, -24, 0, 24, 0, 0, 2);
        for (Foothold other : new Foothold[]{
                floor(2, 24, 0, 100, 0, 0, 0),
                floor(3, 24, 0, 100, 0, 1, 0),
                floor(2, 25, 0, 100, 0, 1, 0),
                floor(2, 24, 1, 100, 0, 1, 0),
                floor(2, 20, 0, 100, 0, 1, 0)}) {
            FootholdTree tree = tree(home, other);
            assertFalse(check(begin(tree), tree, 40, 0, true, 5));
        }
        FootholdTree edge = tree(home);
        assertFalse(check(begin(edge), edge, 25, -20, true, 5));
        FootholdTree wall = tree(floor(1, -50, 0, 100, 0, 0, 0), floor(2, 34, -25, 34, 12, 0, 0));
        assertFalse(check(begin(wall), wall, 45, -20, true, 5));
        FootholdTree overlap = tree(floor(1, -50, 0, 100, 0, 0, 0), floor(2, 32, -12, 54, -12, 0, 0));
        assertFalse(check(begin(overlap), overlap, 45, -12, true, 5));
    }

    @Test
    void portalProtectionIncludesBodyLandingAndTheEntirePathBack() {
        FootholdTree tree = flat();
        Lease lease = begin(tree);
        for (Point blocked : new Point[]{new Point(65, -34), new Point(65, 0), new Point(42, 0),
                new Point(10, 0), new Point()}) {
            assertFalse(HuntFooting.allows(lease, tree, new Point(65, -34), MAGNET,
                    60, 80, blocked::equals, true, 0));
        }
    }

    @Test
    void pauseCarriesOriginalHomeAndDeadlineButDoesNotCarryAnAirborneGrace() {
        Object player = new Object(), map = new Object(), orb = new Object();
        FootholdTree tree = tree(floor(1, -24, 0, 24, 0, 0, 2), floor(2, 24, 0, 120, 0, 1, 0));
        Lease lease = begin(tree);
        assertTrue(check(lease, tree, 54, -22, true, 500));
        Requests ids = new Requests();
        ids.rememberReleased(player, map, orb, new Request(1, START, GATHER, MANUAL, 1, 0, 104040000, 30), lease);
        Lease resumed = new Lease(1_000, 1_000, 120);
        Request request = new Request(1, START, GATHER, MANUAL | RESUME, 2, 0, 104040000, 120);
        assertEquals(OK, ids.checkResume(request, player, map, orb, resumed, 1_000));
        assertEquals(lease.end(), resumed.end());
        assertEquals(lease.home, resumed.home);
        assertFalse(check(resumed, tree, 54, -22, false, 1_000));
        assertTrue(check(resumed, tree, 54, 0, false, 1_100));
        assertFalse(check(resumed, tree, 97, 0, true, 1_400));
    }
}
