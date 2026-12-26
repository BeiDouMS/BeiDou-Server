package org.gms.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VCoreCatalogTest {
    @Test void grantsAndLinksAreIndependentOfTheOptionalSpecialCoreListener() {
        int[] evan = {400021012, 400021046, 400021073, 400021095};
        assertArrayEquals(evan, VCoreCatalog.grantSkills(2218));
        assertEquals(0, VCoreCatalog.grantSkills(2217).length);
        assertArrayEquals(new int[]{400020046, 400020051}, VCoreCatalog.linked(10020015));
        assertEquals(0, VCoreCatalog.linked(-1).length);
        VCoreCatalog.grantSkills(2218)[0] = 0;
        assertArrayEquals(evan, VCoreCatalog.grantSkills(2218));
    }
}
