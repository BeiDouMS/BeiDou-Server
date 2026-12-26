package org.gms.constants.inventory;

import org.gms.client.inventory.WeaponType;
import org.gms.server.ItemInformationProvider;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;

@ExtendWith(OfflineGameContext.class)
class AncientBowEquipTest {
    private static final int BOW = 1592000;
    private static final int RELIC = 1353700;

    @Test
    void ancientBowIsDistinctFromOrdinaryBowAndCrossbow() {
        var provider = mock(ItemInformationProvider.class, CALLS_REAL_METHODS);
        assertTrue(ItemConstants.isWeapon(BOW));
        assertTrue(provider.isTwoHanded(BOW));
        assertEquals(WeaponType.ANCIENT_BOW, provider.getWeaponType(BOW));
        assertEquals(WeaponType.BOW.getMaxDamageMultiplier(), WeaponType.ANCIENT_BOW.getMaxDamageMultiplier());
        assertEquals(WeaponType.BOW, provider.getWeaponType(1452000));
        assertEquals(WeaponType.CROSSBOW, provider.getWeaponType(1462000));
        assertFalse(ItemConstants.isAncientBow(1589999));
        assertFalse(ItemConstants.isAncientBow(1600000));
        assertFalse(ItemConstants.isPathfinderRelic(1353699));
        assertFalse(ItemConstants.isPathfinderRelic(1353708));
        assertTrue(EquipSlot.supportsOffHand(1532000, 1352920));
        assertFalse(EquipSlot.supportsOffHand(BOW, 1352920));
        assertFalse(EquipSlot.supportsOffHand(1532000, RELIC));
    }

    @Test
    void bothDirectionsRequireAnActualPathfinderPair() {
        var main = EquipSlot.forItem(BOW, "WpSi");
        var off = EquipSlot.forItem(RELIC, "Si");
        for (int job : new int[]{301, 330, 331, 332}) {
            assertTrue(main.acceptsLoadout(BOW, job, -11, 0));
            assertFalse(main.acceptsLoadout(BOW, job, -111, 0));
            assertFalse(off.acceptsLoadout(BOW, job, -10, 0));
            assertFalse(off.acceptsLoadout(RELIC, job, -110, BOW));
            assertFalse(off.acceptsLoadout(RELIC, job, -10, 0));
            assertFalse(off.acceptsLoadout(1092000, job, -10, BOW));
            assertFalse(main.acceptsLoadout(BOW, job, -11, 1342000));
            for (int item = RELIC; item <= RELIC + 7; item++) {
                assertTrue(EquipSlot.supportsOffHand(BOW, item));
                assertTrue(off.acceptsLoadout(item, job, -10, BOW));
                assertTrue(main.acceptsLoadout(BOW, job, -11, item));
                assertFalse(main.acceptsLoadout(1452000, job, -11, item));
                assertFalse(off.acceptsLoadout(item, job, -10, 1452000));
            }
        }
        for (int job : new int[]{0, 300, 302, 312, 322, 333, 532, 1312, 2312}) {
            assertFalse(main.acceptsLoadout(BOW, job, -11, 0));
            assertFalse(off.acceptsLoadout(RELIC, job, -10, BOW));
        }
    }
}
