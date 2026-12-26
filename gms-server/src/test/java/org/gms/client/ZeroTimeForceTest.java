package org.gms.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ZeroTimeForceTest {
    @Test void baseAndEnhancedRecoveryFollowTheGenerator() {
        assertEquals(5, ZeroTimeForce.recovery(0));
        assertEquals(5, ZeroTimeForce.recovery(9));
        assertEquals(6, ZeroTimeForce.recovery(10));
        assertEquals(6, ZeroTimeForce.recovery(20));
    }

    @Test void costsAreForPrimarySkillsAndStancesOnly() {
        assertEquals(50, ZeroTimeForce.cost(400011015));
        assertEquals(50, ZeroTimeForce.cost(400011039));
        assertEquals(10, ZeroTimeForce.cost(400011098));
        assertEquals(10, ZeroTimeForce.cost(400011100));
        assertEquals(0, ZeroTimeForce.cost(400011134));
        assertEquals(-1, ZeroTimeForce.cost(400011040));
        assertEquals(-1, ZeroTimeForce.cost(400011135));
    }

    @Test void surplusMpCannotBuyAnotherCast() {
        assertEquals(100, ZeroTimeForce.available(1250, 1250));
        assertEquals(50, ZeroTimeForce.available(1200, 1250));
        assertEquals(0, ZeroTimeForce.available(1150, 1250));
        assertEquals(0, ZeroTimeForce.available(200, 1250));
        assertEquals(34, ZeroTimeForce.available(34, 100));
        assertEquals(59, ZeroTimeForce.available(59, 59));
    }

    @Test void reloginKeepsTheReserveWithoutAnOnlineHighWaterMark() {
        Character loaded = mock(Character.class);
        when(loaded.getJob()).thenReturn(Job.ZERO);
        when(loaded.getCurrentMaxMp()).thenReturn(1250);
        when(loaded.getMp()).thenReturn(1150, 1150, 1200, 1200);
        assertFalse(ZeroTimeForce.canPay(loaded, 400011039));
        assertTrue(ZeroTimeForce.canPay(loaded, 400011039));
    }

    @Test void otherJobsCannotPayEvenForFreeCastOrReturn() {
        Character other = mock(Character.class);
        when(other.getJob()).thenReturn(Job.HERO);
        assertFalse(ZeroTimeForce.canPay(other, 400011134));
        assertFalse(ZeroTimeForce.spend(other, 400011039));
        assertFalse(ZeroTimeForce.spendFlashReturn(other));
        assertTrue(ZeroTimeForce.spend(other, 400011073));
    }
}
