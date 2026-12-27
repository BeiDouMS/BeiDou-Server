package org.gms.net.server.channel.handlers;

import org.gms.client.inventory.Equip;
import org.gms.client.inventory.NirvanaFlame;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.function.IntUnaryOperator;

import static org.gms.net.server.channel.handlers.FlameRollHandler.*;
import static org.junit.jupiter.api.Assertions.*;

class FlameRollHandlerTest {
    private static final int WEAPON = 1302248;
    private static final int HAT = 1002222;

    private static IntUnaryOperator draws(int... values) {
        var stream = java.util.Arrays.stream(values).iterator();
        return bound -> {
            int value = stream.nextInt();
            assertTrue(value >= 0 && value < bound);
            return value;
        };
    }

    @Test
    void materialTypeSeparatesChoiceFromItsMinimumTier() {
        assertEquals(8, ALLOWED_FLAME_IDS.size());
        for (int id : new int[]{2048748, 2048751, 2048753, 2048755, 5064501}) {
            assertTrue(isChoiceFlame(id));
            assertNull(roll(new Equip(WEAPON, (short) 1), id));
        }
        for (int id : new int[]{2048716, 2048717, 5064502}) assertFalse(isChoiceFlame(id));
        assertEquals(0, selectTier(5062001, 88));
    }

    @Test
    void sourceConfigurationUsesOneDrawAndCapsLowLevelGear() {
        assertEquals(1, lineCount(200, false, 25));
        assertEquals(2, lineCount(29, false, 24));
        assertEquals(3, lineCount(30, false, 24));
        assertEquals(3, lineCount(109, false, 24));
        assertEquals(4, lineCount(110, false, 24));
        assertEquals(4, lineCount(1, true, 99));
        assertEquals(1, lineCount(250, false, 99));
    }

    @Test
    void inverseTierSamplingHonorsConfiguredThresholds() {
        for (int id : new int[]{2048716, 2048748, 2048751, 5064501}) {
            assertEquals(4, selectTier(id, 19));
            assertEquals(3, selectTier(id, 20));
            assertEquals(2, selectTier(id, 50));
            assertEquals(1, selectTier(id, 80));
        }
        for (int id : new int[]{2048717, 2048753, 2048755}) {
            assertEquals(5, selectTier(id, 9));
            assertEquals(4, selectTier(id, 10));
            assertEquals(3, selectTier(id, 30));
            assertEquals(2, selectTier(id, 60));
        }
        assertEquals(7, selectTier(5064502, 2));
        assertEquals(6, selectTier(5064502, 3));
        assertEquals(5, selectTier(5064502, 8));
    }

    @Test
    void readTemplatePadMadAndFallbackToPhysicalForNoMagicWeapon() {
        var stats = Map.of("reqLevel", 140, "PAD", 100, "MAD", 200, "watk", 2, "matk", 3);
        var attack = generate(2048716, WEAPON, stats, 250, draws(99, 50, 970));
        var magic = generate(2048716, WEAPON, stats, 250, draws(99, 50, 1020));
        assertEquals(9, attack.flame().getNwatk());
        assertEquals(18, magic.flame().getNmatk());
        var fallback = generate(2048716, WEAPON, Map.of("reqLevel", 140, "PAD", 100), 250, draws(99, 50, 1020));
        assertEquals(9, fallback.flame().getNmatk());
        assertEquals(8, computeValue("nwatk", 140, 2, true, 100, 0, true));
        assertEquals(2, computeValue("nmatk", 140, 2, false, 100, 0));
    }

    @Test
    void hpStatsAndDefenseBoundaries() {
        assertEquals(6, computeValue("nhp", 9, 2, false, 0, 0));
        assertEquals(60, computeValue("nmp", 30, 2, false, 0, 0));
        assertEquals(180, computeValue("nhp", 31, 2, false, 0, 0));
        assertEquals(1400, computeValue("nhp", 201, 2, false, 0, 0));
        assertEquals(22, computeValue("nwdef", 200, 2, false, 0, 0));
        assertEquals(20, computeValue("nstr", 201, 2, false, 0, 0));
    }

    @Test
    void pairedStatsMergeWithinOneRollAndNeverAccumulateOnPriorRoll() {
        var equip = new Equip(HAT, (short) 2);
        equip.setNirvanaFlame(NirvanaFlame.fromRoll(Map.of("nstr", 78, "nignorePDR", 15)));
        var old = current(equip);
        var candidate = generate(2048748, HAT, Map.of("reqLevel", 20), 250,
                draws(0, 99, 0, 99, 210));
        assertEquals(3, candidate.flame().getNstr());
        assertEquals(1, candidate.flame().getNdex());
        assertEquals(old, current(equip));
        assertThrows(UnsupportedOperationException.class, () -> candidate.values().set(0, (short) 99));
        candidate.flame().setNstr((short) 99);
        applyCandidate(equip, candidate, false);
        assertEquals(3, equip.getNirvanaFlame().getNstr());
        assertEquals(0, equip.getNirvanaFlame().getNignorePDR());
        assertEquals(candidate, current(equip));
        applyCandidate(equip, candidate, false);
        assertEquals(candidate, current(equip));
        assertEquals(78, old.flame().getNstr());
    }

    @Test
    void onlyRealBossRewardsHaveFourLinesAndOnlyHighWeaponsRollDamage() {
        var normal = generate(2048717, WEAPON, Map.of("reqLevel", 130, "PAD", 100), 250, draws(99, 99, 1120));
        assertEquals(4, normal.flame().getNbossDamage());
        var armor = generate(2048717, HAT, Map.of("reqLevel", 130), 250, draws(99, 99, 1120));
        assertEquals(2, armor.flame().getNspeed());
        assertEquals(0, armor.flame().getNbossDamage());
        var boss = generate(2048716, HAT, Map.of("reqLevel", 10, "bossReward", 1), 250,
                draws(99, 99, 0, 99, 0, 99, 0, 99, 0));
        assertEquals(4, boss.values().stream().filter(i -> i > 0).count());
        assertEquals(0, boss.flame().getNallStat());
    }

    @Test
    void invalidItemTargetOrLevelCannotStartPayment() {
        assertNull(generate(2048716, HAT, null, 250, draws()));
        assertNull(generate(2048716, HAT, Map.of("cash", 1), 250, draws()));
        assertNull(generate(2048716, HAT, Map.of("reqLevel", 251), 250, draws()));
        assertNull(generate(2048716, 2048717, Map.of(), 250, draws()));
        assertNull(generate(2048799, HAT, Map.of(), 250, draws()));
        assertNotNull(generate(2048716, HAT, Map.of("reqLevel", 250), 250, draws(99, 99, 0)));
        assertNotNull(generate(5064502, HAT, Map.of("reqLevel", 251), 250, draws(99, 99, 0)));
    }
}
