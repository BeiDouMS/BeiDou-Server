package org.gms.client;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ArtisanPillTest {
    @Test void pillRespectsActualCapsAndFullIntegerPools() {
        var chr=mock(AbstractCharacterObject.class,withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
        chr.setListener(mock(AbstractCharacterListener.class));
        chr.localMaxHp=51000;
        chr.localMaxMp=46000;
        chr.hp=50000;
        chr.mp=34000;
        assertTrue(chr.recoverArtisanPill(true));
        assertEquals(51000,chr.getHp());
        assertEquals(34000,chr.getMp());
        assertFalse(chr.recoverArtisanPill(true));
        assertTrue(chr.recoverArtisanPill(false));
        assertEquals(36000,chr.getMp());
        assertEquals(51000,chr.getHp());
        chr.hp=0;
        assertFalse(chr.recoverArtisanPill(true));
        assertFalse(chr.recoverArtisanPill(false));
    }
}
