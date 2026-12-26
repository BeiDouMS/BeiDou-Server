package org.gms.server;

import java.awt.Point;
import org.gms.server.maps.Foothold;
import org.gms.server.maps.FootholdTree;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VSkillLandingTest {
    @Test void unequalHeightDoesNotCancelTheCast() {
        var tree = new FootholdTree(new Point(0, 0), new Point(200, 1000));
        assertFalse(VSkillTimeline.crossesWall(tree, new Point(-123, 455), new Point(-93, 454)));
        assertFalse(VSkillTimeline.crossesWall(tree, new Point(-93, 454), new Point(-123, 455)));
    }

    @Test void doesNotCrossWallsInEitherDirection() {
        var tree = new FootholdTree(new Point(0, 0), new Point(200, 1000));
        tree.insert(new Foothold(new Point(100, 471), new Point(100, 399), 1));
        assertTrue(VSkillTimeline.crossesWall(tree, new Point(88, 455), new Point(118, 454)));
        assertTrue(VSkillTimeline.crossesWall(tree, new Point(118, 454), new Point(88, 455)));
        assertFalse(VSkillTimeline.crossesWall(tree, new Point(118, 492), new Point(88, 494)));
    }

    @Test void handlesReversedWallEndpoints() {
        var tree = new FootholdTree(new Point(0, 0), new Point(200, 1000));
        tree.insert(new Foothold(new Point(100, 399), new Point(100, 471), 1));
        assertTrue(VSkillTimeline.crossesWall(tree, new Point(88, 455), new Point(118, 454)));
        assertTrue(VSkillTimeline.crossesWall(tree, new Point(118, 454), new Point(88, 455)));
        assertFalse(VSkillTimeline.crossesWall(tree, new Point(118, 492), new Point(88, 494)));
    }

    @Test void hitboxDoesNotExtendTenPixelsAcrossTheWall() {
        var tree = new FootholdTree(new Point(0, 0), new Point(1090, 1000));
        var start = new Point(0, 455);
        var end = new Point(540, 455);
        assertEquals(550, VSkillSeries.dashReach(tree, start, end));
        tree.insert(new Foothold(new Point(545, 399), new Point(545, 471), 1));
        assertEquals(540, VSkillSeries.dashReach(tree, start, end));
        assertEquals(540, VSkillSeries.dashReach(tree, new Point(1090, 455), new Point(550, 455)));
        assertEquals(270, VSkillSeries.dashReach(tree, start, new Point(270, 455)));
    }
}
