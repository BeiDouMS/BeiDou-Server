package org.gms.server.maps;

import org.gms.constants.id.MapId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FieldReturnRecoveryTest {
    @Test void onlyExactBrokenTargetsAreConsidered() {
        for (int id : new int[]{0,17050,MapId.NONE,17000,170001}) {
            assertEquals(id,FieldReturnRecovery.select(17050,id,false,n -> fail("unexpected lookup")));
        }
        assertEquals(170000,FieldReturnRecovery.select(17051,170000,false,n -> fail("wrong source")));
        assertEquals(170000,FieldReturnRecovery.select(17050,170000,true,n -> fail("wrong type")));
        assertEquals(7080004,FieldReturnRecovery.select(708000429,7080004,false,n -> fail("wrong type")));
    }

    @Test void restoredSceneTakesPriorityOverFallback() {
        for (boolean logout : new boolean[]{false,true}) {
            assertEquals(14001,FieldReturnRecovery.select(14414,14001,logout,n -> n == 14001));
            assertEquals(14401,FieldReturnRecovery.select(14414,14001,logout,n -> n == 14401));
            assertEquals(14414,FieldReturnRecovery.select(14414,14001,logout,n -> false));
        }
        assertEquals(708000400,FieldReturnRecovery.select(708000429,7080004,true,n -> n == 708000400));
        assertEquals(17000,FieldReturnRecovery.select(17301,170000,false,n -> n == 17000));
        assertEquals(910000000,FieldReturnRecovery.select(910000077,910000078,false,n -> n == 910000000));
    }

    @Test void retiredStagesDoNotProgressOrReturnAbsentIds() {
        for (int i=0;i<4;i++) {
            int field = 867250020 + i*10;
            int missing = 867250113 + i;
            for (boolean logout : new boolean[]{false,true}) {
                assertEquals(MapId.HENESYS,FieldReturnRecovery.select(field,missing,logout,n -> n == MapId.HENESYS));
                assertEquals(field,FieldReturnRecovery.resolve(field,missing,logout,path -> null));
            }
        }
    }
}
