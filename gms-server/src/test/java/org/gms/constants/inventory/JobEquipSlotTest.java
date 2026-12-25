package org.gms.constants.inventory;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 只使用已核对的槽位字段与编号，不加载服务、资源或数据库。 */
class JobEquipSlotTest {
    private static final int DAGGER = 1332052;
    private static final int BLADE = 1342008;

    private static boolean canEquip(int job, int itemId, String islot, int dst, int pairedItemId, boolean cash) {
        EquipSlot slot = EquipSlot.forItem(itemId, islot);
        return slot.acceptsLoadout(itemId, job, dst, pairedItemId) && slot.isAllowed(dst, cash);
    }

    @Test
    void dragonPiecesHaveDistinctPositionsAndNeverOccupyMountSlots() {
        EquipSlot[] expected = {EquipSlot.DRAGON_MASK, EquipSlot.DRAGON_PENDANT,
                EquipSlot.DRAGON_WINGS, EquipSlot.DRAGON_TAIL};
        for (int i = 0; i < expected.length; i++) {
            int itemId = 1942000 + i * 10000;
            int dst = -1000 - i;
            assertEquals(expected[i], EquipSlot.forItem(itemId, "Tm"));
            assertTrue(EquipSlot.isDragonPosition(dst));
            assertTrue(canEquip(2200, itemId, "Tm", dst, 0, false));
            for (int job = 2210; job <= 2218; job++) {
                assertTrue(canEquip(job, itemId, "Tm", dst, 0, false));
            }
            for (int job : new int[]{0, 200, 430, 900, 910, 2001, 2201, 2209, 2219}) {
                assertFalse(canEquip(job, itemId, "Tm", dst, 0, false));
            }
            for (int other : new int[]{-18, -19, -118, -1000, -1001, -1002, -1003, dst - 100, -1200}) {
                assertEquals(other == dst, canEquip(2218, itemId, "Tm", other, 0, true));
            }
            assertFalse(canEquip(2218, 1902000, "Tm", dst, 0, true));
        }
    }

    @Test
    void mountSaddleAndAdjacentPositionsKeepTheirOriginalMeaning() {
        assertTrue(canEquip(2218, 1902000, "Tm", -18, 0, false));
        assertTrue(canEquip(2218, 1912000, "Sd", -19, 0, false));
        assertTrue(canEquip(400, 1902000, "Tm", -118, 0, true));
        for (int pos : new int[]{-1004, -999, -1200, -18, -10, 1000}) {
            assertFalse(EquipSlot.isDragonPosition(pos));
        }
    }

    @Test
    void bladeRequiresRealDaggerAndAdvancedDualBladeJob() {
        for (int blade : new int[]{1342000, BLADE, 1342103}) {
            for (int job = 430; job <= 434; job++) {
                assertTrue(canEquip(job, blade, "Si", -10, DAGGER, false));
            }
            for (int job : new int[]{0, 400, 420, 422, 429, 435, 900, 910, 2218}) {
                assertFalse(canEquip(job, blade, "Si", -10, DAGGER, false));
            }
            for (int main : new int[]{0, 1302000, 1402000, 1472000, 1702000, BLADE}) {
                assertFalse(canEquip(434, blade, "Si", -10, main, false));
            }
            for (int pos : new int[]{-11, -110, -111, -18, -1000}) {
                assertFalse(canEquip(434, blade, "Si", pos, DAGGER, true));
            }
        }
    }

    @Test
    void replacingOrRemovingMainHandRespectsExistingBlade() {
        assertTrue(canEquip(430, DAGGER, "Wp", -11, BLADE, false));
        assertFalse(canEquip(422, DAGGER, "Wp", -11, BLADE, false));
        assertFalse(canEquip(434, 1302000, "Wp", -11, BLADE, false));
        assertFalse(canEquip(434, 1402000, "WpSi", -11, BLADE, false));
        assertTrue(EquipSlot.hasPairedBlade(-11, BLADE));
        assertFalse(EquipSlot.hasPairedBlade(-10, BLADE));
        assertFalse(EquipSlot.hasPairedBlade(-111, BLADE));
        assertFalse(EquipSlot.hasPairedBlade(-11, 1092000));
        assertFalse(EquipSlot.hasPairedBlade(-11, 0));
    }

    @Test
    void shieldAndUnrelatedWeaponTypesAreNotReclassifiedAsBlades() {
        assertTrue(canEquip(100, 1092000, "Si", -10, 1302000, false));
        assertTrue(canEquip(430, 1092000, "Si", -10, DAGGER, false));
        assertTrue(canEquip(2200, 1352942, "Si", -10, 1382035, false));
        assertTrue(canEquip(100, 1302000, "Wp", -11, 1092000, false));
        assertTrue(canEquip(430, BLADE, "Wp", -11, 0, false));
        assertFalse(canEquip(430, BLADE, "Wp", -10, DAGGER, false));
    }
}
