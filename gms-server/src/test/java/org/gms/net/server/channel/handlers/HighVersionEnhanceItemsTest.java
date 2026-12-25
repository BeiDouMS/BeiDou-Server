package org.gms.net.server.channel.handlers;

import org.junit.jupiter.api.Test;

import static org.gms.net.server.channel.handlers.HighVersionEnhanceItems.action;
import static org.gms.net.server.channel.handlers.HighVersionEnhanceItems.maxCubeRank;
import static org.gms.net.server.channel.handlers.HighVersionEnhanceItems.specialScroll;
import static org.gms.net.server.channel.handlers.HighVersionEnhanceItems.stampSuccessPercent;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HighVersionEnhanceItemsTest {
    @Test
    void unsupportedSpecialItemsNeverFallThroughToNormalScrolls() {
        for (int prefix : new int[]{20482, 20483, 20484, 20487, 20495}) {
            assertTrue(specialScroll(prefix * 100));
            assertTrue(specialScroll(prefix * 100 + 99));
            assertEquals(0, action(prefix * 100 + 99));
        }
        for (int id : new int[]{2048199, 2048500, 2048699, 2048800, 2049499, 2049600, 5062000}) {
            assertFalse(specialScroll(id));
        }
    }

    @Test
    void mainAndAdditionalCubesUseSeparateActionsAndRankCaps() {
        int[][] cubes = {
                {5062000, 1, 3}, {5062002, 1, 4}, {5062009, 1, 4},
                {5062010, 2, 4}, {5062090, 2, 4},
                {5062500, 4, 4}, {5062501, 4, 4}, {5062502, 4, 4}, {5062503, 5, 4}
        };
        for (int[] cube : cubes) {
            int id = cube[0];
            assertEquals(cube[1], action(id), "action " + id);
            assertEquals(cube[2], maxCubeRank(id), "rank " + id);
            assertEquals(0, stampSuccessPercent(id));
        }
    }

    @Test
    void stampRatesBelongToTheConsumableAndItsOwnPotentialGroup() {
        int[][] stamps = {{2049500, 12, 80}, {2049501, 12, 50}, {2048300, 13, 60}, {2048301, 13, 80}};
        for (int[] stamp : stamps) {
            int id = stamp[0];
            assertEquals(stamp[1], action(id), "action " + id);
            assertEquals(stamp[2], stampSuccessPercent(id), "rate " + id);
            assertEquals(0, maxCubeRank(id));
        }
    }

    @Test
    void unsupportedSpecialCubesNeverFallBackToAnOrdinaryReroll() {
        for (int id : new int[]{5062001, 5062005, 5062006, 5062022, 5062024, 5062026,
                5062100, 5062102, 5062103, 5062113, 5062400, 5062504, 10000}) {
            assertEquals(0, action(id), "action " + id);
            assertEquals(0, maxCubeRank(id));
        }
    }

    @Test
    void locksVouchersAndUnverifiedStampsAreNotStamps() {
        for (int id : new int[]{5060001, 5061000, 5061001, 5061002, 5061003, 5061004,
                5061101, 5061102, 5061103, 5530111, 5530124, 5530268, 5530269,
                2049502, 2048200, 2048302, 2048403, 0, -1}) {
            assertEquals(0, action(id), "action " + id);
            assertEquals(0, stampSuccessPercent(id));
        }
    }
}
