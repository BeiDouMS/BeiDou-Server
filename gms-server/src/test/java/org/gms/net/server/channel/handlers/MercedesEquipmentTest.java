package org.gms.net.server.channel.handlers;

import org.gms.client.inventory.WeaponType;
import org.gms.constants.inventory.EquipSlot;
import org.gms.constants.inventory.ItemConstants;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(OfflineGameContext.class)
class MercedesEquipmentTest {
    @Test
    void restrictDualBowgunToMatchingJobsAndActualMagicArrowSlot() {
        assertTrue(ItemConstants.isWeapon(1522000));
        assertEquals(3.6, WeaponType.DUAL_BOWGUN.getMaxDamageMultiplier(), 0.001);
        for (int job : new int[]{2300, 2310, 2311, 2312}) {
            assertTrue(EquipSlot.WEAPON.acceptsLoadout(1522000, job, -11, 0));
            for (int id : new int[]{1352000, 1352013}) {
                assertTrue(EquipSlot.SHIELD.acceptsLoadout(id, job, -10, 1522000));
                assertTrue(EquipSlot.supportsOffHand(1522000, id));
                assertTrue(RangedAttackHandler.canShootDualBowgun(job, 1522000, id));
                assertFalse(EquipSlot.SHIELD.acceptsLoadout(id, job, -110, 1522000));
                assertFalse(EquipSlot.SHIELD.acceptsLoadout(id, job, -10, 0));
                assertFalse(EquipSlot.WEAPON_2.acceptsLoadout(1592000, job, -11, id));
                assertFalse(EquipSlot.WEAPON.acceptsLoadout(1302000, job, -11, id));
            }
            for (int id : new int[]{0, 1351999, 1352014, 1353700, 1092000}) {
                assertFalse(EquipSlot.supportsOffHand(1522000, id));
                assertFalse(RangedAttackHandler.canShootDualBowgun(job, 1522000, id));
            }
        }
        for (int job : new int[]{2002, 301, 312, 322, 1312, 2313}) {
            assertFalse(EquipSlot.WEAPON.acceptsLoadout(1522000, job, -11, 0));
            assertFalse(EquipSlot.SHIELD.acceptsLoadout(1352000, job, -10, 1522000));
            assertFalse(RangedAttackHandler.canShootDualBowgun(job, 1522000, 1352000));
        }
    }
}
