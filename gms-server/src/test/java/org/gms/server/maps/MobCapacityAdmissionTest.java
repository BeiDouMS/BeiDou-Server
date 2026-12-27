package org.gms.server.maps;

import org.gms.server.mobvac.MobVacMapValidator;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;

class MobCapacityAdmissionTest {
    private static final int TRAINING_FIELD = 104040000;

    private static MobVacMapValidator.RejectCode check(MapleMap map, boolean liveBoss) {
        return MobVacMapValidator.validateMapFlags(TRAINING_FIELD, true, false, false, false,
                0, -1, map.getFixedMobCapacity(), true, false, true, false, liveBoss, Set.of()).code();
    }

    @Test
    void defaultLimitDoesNotMakeAnOrdinaryFieldFixed() {
        // Skip the map constructor and its aggro coordinator. Exercise the real capacity methods.
        MapleMap map = mock(MapleMap.class, CALLS_REAL_METHODS);
        map.setLoadedMobCapacity(null);
        assertEquals(500, map.getMobCapacity());
        assertEquals(-1, map.getFixedMobCapacity());
        assertEquals(MobVacMapValidator.RejectCode.OK, check(map, false));
        assertEquals(MobVacMapValidator.RejectCode.HAS_BOSS_OR_ELITE, check(map, true));
    }

    @Test
    void explicitLimitsIncludingFiveHundredStillBlockAdmission() {
        MapleMap map = mock(MapleMap.class, CALLS_REAL_METHODS);
        for (int capacity : new int[]{500, 30, 0}) {
            map.setLoadedMobCapacity(capacity);
            assertEquals(capacity, map.getMobCapacity());
            assertEquals(capacity, map.getFixedMobCapacity());
            assertEquals(MobVacMapValidator.RejectCode.NOT_WILD_FIELD, check(map, false));
        }
        map.setLoadedMobCapacity(null);
        map.setMobCapacity(500);
        assertEquals(MobVacMapValidator.RejectCode.NOT_WILD_FIELD, check(map, false));
        map.setMobCapacity(-1);
        assertEquals(-1, map.getMobCapacity());
        assertEquals(MobVacMapValidator.RejectCode.OK, check(map, false));
    }
}
