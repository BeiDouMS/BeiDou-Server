package org.gms.constants.inventory;

import org.gms.client.inventory.WeaponType;
import org.gms.server.ItemInformationProvider;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class HandCannonEquipTest {
    private static final int CANNON = 1532000;

    @Test
    void cannonHasItsOwnTwoHandedTypeWithoutReclassifyingOtherWeapons() {
        var items = mock(ItemInformationProvider.class, CALLS_REAL_METHODS);
        for (int id : new int[]{1530000, CANNON, 1532124, 1532146, 1539999}) {
            assertTrue(ItemConstants.isWeapon(id));
            assertTrue(ItemConstants.isHandCannon(id));
            assertEquals(WeaponType.HAND_CANNON, items.getWeaponType(id));
            assertTrue(items.isTwoHanded(id));
        }
        assertEquals(3.6, WeaponType.HAND_CANNON.getMaxDamageMultiplier());
        assertEquals(WeaponType.GUN, items.getWeaponType(1492000));
        assertEquals(WeaponType.KNUCKLE, items.getWeaponType(1482000));
        for (int id : new int[]{1529999, 1540000, 2532124, 1492000}) {
            assertFalse(ItemConstants.isHandCannon(id));
            assertNotEquals(WeaponType.HAND_CANNON, items.getWeaponType(id));
        }
    }

    @Test
    void onlyCannoneersCanEquipTheRealMainHand() {
        for (int job : new int[]{501, 530, 531, 532}) {
            assertTrue(EquipSlot.forItem(CANNON, "Wp").acceptsLoadout(CANNON, job, -11, 0));
            assertTrue(EquipSlot.WEAPON_2.acceptsLoadout(CANNON, job, -11, 0));
            assertFalse(EquipSlot.WEAPON_2.acceptsLoadout(CANNON, job, -111, 0));
            assertFalse(EquipSlot.SHIELD.acceptsLoadout(CANNON, job, -10, 0));
            assertFalse(EquipSlot.WEAPON_2.acceptsLoadout(CANNON, job, -11, 1342008));
        }
        for (int job : new int[]{0, 430, 500, 510, 522, 529, 533, 1512}) {
            assertFalse(EquipSlot.WEAPON_2.acceptsLoadout(CANNON, job, -11, 0));
        }
    }
}
