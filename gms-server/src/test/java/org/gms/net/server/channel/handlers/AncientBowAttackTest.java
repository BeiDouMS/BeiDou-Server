package org.gms.net.server.channel.handlers;

import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(OfflineGameContext.class)
class AncientBowAttackTest {
    @Test
    void virtualArrowNeedsTheRealWeaponPairOnAPathfinder() {
        for (int job : new int[]{301, 330, 331, 332}) {
            for (int id : new int[]{1353700, 1353707}) {
                assertTrue(RangedAttackHandler.canShootAncientBow(job, 1592000, id));
                assertFalse(RangedAttackHandler.canShootAncientBow(job, 1452000, id));
                assertFalse(RangedAttackHandler.canShootAncientBow(job, 0, id));
            }
            for (int id : new int[]{0, 1353699, 1353708, 1352000, 1092000}) {
                assertFalse(RangedAttackHandler.canShootAncientBow(job, 1592000, id));
            }
        }
        for (int job : new int[]{0, 300, 312, 322, 333, 431, 1312, 2312}) {
            assertFalse(RangedAttackHandler.canShootAncientBow(job, 1592000, 1353700));
        }
    }
}
