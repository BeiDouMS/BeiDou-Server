package org.gms.constants.inventory;

import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(OfflineGameContext.class)
class PowderKegEquipTest {
    @Test
    void kegIsTheOnlyShieldExceptionForCannons() {
        final int main = 1532000;
        for (int id = 1352920; id <= 1352929; id++) {
            assertTrue(EquipSlot.isCannonPair(main, id));
            assertTrue(EquipSlot.SHIELD.acceptsLoadout(id, 530, -10, main));
            assertTrue(EquipSlot.WEAPON.acceptsLoadout(1532124, 532, -11, id));
            assertFalse(EquipSlot.WEAPON.acceptsLoadout(1492000, 532, -11, id));
            assertFalse(EquipSlot.SHIELD.acceptsLoadout(id, 532, -110, main));
            assertFalse(EquipSlot.SHIELD.acceptsLoadout(id, 522, -10, main));
            assertFalse(EquipSlot.SHIELD.acceptsLoadout(id, 530, -10, 0));
            assertFalse(EquipSlot.SHIELD.acceptsLoadout(id, 532, -10, 1492000));
            assertFalse(EquipSlot.WEAPON.acceptsLoadout(id, 532, -11, 0));
        }
        for (int other : new int[]{0, 1092000, 1342000, 1352600, 1352919, 1352930}) {
            assertFalse(EquipSlot.isCannonPair(main, other));
            if (other != 0) assertFalse(EquipSlot.SHIELD.acceptsLoadout(other, 532, -10, main));
        }
        assertFalse(EquipSlot.isCannonPair(1492000, 1352920));
        assertTrue(EquipSlot.SHIELD.acceptsLoadout(1352600, 522, -10, 1492000));
    }
}
