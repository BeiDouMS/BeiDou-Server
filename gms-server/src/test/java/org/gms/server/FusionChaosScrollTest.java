package org.gms.server;

import org.gms.client.inventory.Equip;
import org.gms.constants.id.ItemId;
import org.gms.constants.inventory.ItemConstants;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class FusionChaosScrollTest {
    private static final List<Integer> REQ = IntStream.concat(IntStream.rangeClosed(1112763, 1112778),
            IntStream.rangeClosed(1132192, 1132207)).boxed().toList();
    private static final Map<String, Integer> A = Map.of("success", 60, "randstat", 1);
    private static final Map<String, Integer> B = Map.of("success", 40, "randstat", 1, "cursed", 100,
            "noNegative", 1, "RandVol", 1);
    private static final Map<String, Integer> C = Map.of("success", 30, "randstat", 1, "cursed", 100,
            "noNegative", 1);

    private static Equip target(int id) {
        var e = new Equip(id, (short) 1);
        e.setUpgradeSlots((byte) 3);
        e.setWatk((short) 10);
        e.setHp((short) 100);
        return e;
    }

    @Test
    void twoExactWhitelistsRequireCompleteNonCashTemplatesAndValidOptions() {
        for (int id : REQ) {
            assertTrue(FusionChaosScroll.applicable(2049144, id, (short) 0, A));
            assertTrue(FusionChaosScroll.applicable(2049145, id, (short) 0, B));
            assertTrue(FusionChaosScroll.applicable(2049146, id, (short) 0, C));
            assertTrue(FusionChaosScroll.target(target(id), REQ, Map.of("cash", 0)));
        }
        for (int id : new int[]{1112762, 1112779, 1132191, 1132208, 1910001}) {
            assertFalse(FusionChaosScroll.applicable(2049144, id, (short) 0, A));
        }
        var gear = target(1112763);
        assertFalse(FusionChaosScroll.target(gear, List.of(), Map.of()));
        var duplicate = new ArrayList<>(REQ);
        duplicate.set(7, 1112763);
        assertFalse(FusionChaosScroll.target(gear, duplicate, Map.of()));
        assertFalse(FusionChaosScroll.target(gear, REQ, Map.of("cash", 1)));
        assertFalse(FusionChaosScroll.applicable(2049145, 1112763, (short) 0, C));
        assertFalse(FusionChaosScroll.applicable(2049146, 1112763, ItemConstants.LOCK, C));
        assertFalse(FusionChaosScroll.is(2049143));
        assertFalse(FusionChaosScroll.is(2049147));
        gear.setUpgradeSlots((byte) 0);
        assertFalse(FusionChaosScroll.target(gear, REQ, Map.of()));
    }

    @Test
    void fourteenExistingPositiveStatsOnlyWithExactRateBoundaries() {
        for (var stats : List.of(A, B, C)) {
            var e = target(1132207);
            e.setHands((short) 3);
            int rate = stats.get("success");
            var rolled = FusionChaosScroll.apply(e, stats, false, 0, false, false,
                    n -> n == 100 ? rate - 1 : n == 5 ? 4 : 0);
            assertSame(e, rolled);
            assertEquals(2, e.getUpgradeSlots());
            assertEquals(1, e.getLevel());
            assertEquals(stats == A ? 5 : 15, e.getWatk());
            assertEquals(stats == A ? 95 : 105, e.getHp());
            assertEquals(3, e.getHands());
            assertEquals(0, e.getMatk());
            var failed = target(1112778);
            var outcome = FusionChaosScroll.apply(failed, stats, false, 0, false, false, n -> rate);
            if (stats == A) assertSame(failed, outcome);
            else assertNull(outcome);
            assertEquals(2, failed.getUpgradeSlots());
            assertEquals(0, failed.getLevel());
            assertEquals(10, failed.getWatk());
        }
    }

    @Test
    void whiteScrollPreservesSlotButDoesNotPreventDestructionAndShieldsAreSpentOnce() {
        var e = target(1112763);
        assertNull(FusionChaosScroll.apply(e, B, true, 0, false, false, n -> 99));
        assertEquals(3, e.getUpgradeSlots());
        e.setFlag((short) (0xB000 | ItemConstants.SHIELD_PROTECTION_MASK));
        assertSame(e, FusionChaosScroll.apply(e, B, false, 0, false, false, n -> 99));
        assertEquals(3, e.getUpgradeSlots());
        assertEquals((short) 0xB000, e.getFlag());
        assertNull(FusionChaosScroll.apply(e, B, false, 0, false, false, n -> 99));
    }

    @Test
    void vegaSixtyUsesNinetyAndKeepsOtherStatsIntact() {
        for (int roll : new int[]{89, 90}) {
            var e = target(1112763);
            assertSame(e, FusionChaosScroll.apply(e, A, false, ItemId.VEGAS_SPELL_60, false, false,
                    n -> n == 100 ? roll : 1));
            assertEquals(roll == 89 ? 1 : 0, e.getLevel());
            assertEquals(roll == 89 ? 12 : 10, e.getWatk());
        }
    }
}
