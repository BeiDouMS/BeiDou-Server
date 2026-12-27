package org.gms.server.maps;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FixedDropQuantityTest {
    @Test
    void fixedAmountsDoNotCallRandomWithAZeroBound() {
        assertEquals(40, MapleMap.rollDropQuantity(40, 40));
        assertEquals(3, MapleMap.rollDropQuantity(3, 3));
        assertEquals(0, MapleMap.rollDropQuantity(0, 0));
    }

    @Test
    void onePossibleValueUsesTheExistingUpperExclusiveRule() {
        assertEquals(40, MapleMap.rollDropQuantity(40, 41));
    }
}
