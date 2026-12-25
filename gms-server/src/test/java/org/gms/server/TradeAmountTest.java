package org.gms.server;

import org.junit.jupiter.api.Test;

import java.math.BigInteger;

import static org.junit.jupiter.api.Assertions.*;

class TradeAmountTest {
    @Test
    void feesUseTheFullAmountAndFloorEveryTier() {
        long[] starts = {0, 100_000, 1_000_000, 5_000_000, 10_000_000, 25_000_000, 100_000_000};
        int[] rates = {0, 8, 18, 30, 40, 50, 60};
        for (int i = 0; i < starts.length; i++) {
            long end = i + 1 < starts.length ? starts[i + 1] - 1 : Long.MAX_VALUE;
            for (long amount : new long[] {starts[i], starts[i] + 999, end}) {
                long expected = BigInteger.valueOf(amount).multiply(BigInteger.valueOf(rates[i]))
                        .divide(BigInteger.valueOf(1000)).longValueExact();
                assertEquals(expected, Trade.getFee(amount));
            }
        }
        assertEquals(592_411_278_806L, Trade.getFee(9_873_521_313_447L));
    }

    @Test
    void walletAndDailyCapsNeverWrap() {
        assertTrue(Trade.fitsAmount(0, Long.MAX_VALUE, Long.MAX_VALUE));
        assertTrue(Trade.fitsAmount(Long.MAX_VALUE - 1, 1, Long.MAX_VALUE));
        assertFalse(Trade.fitsAmount(Long.MAX_VALUE, 1, Long.MAX_VALUE));
        assertFalse(Trade.fitsAmount(1, Long.MAX_VALUE, 1_000_000));
        assertFalse(Trade.fitsAmount(-1, 1, Long.MAX_VALUE));
        assertFalse(Trade.fitsAmount(1, -1, Long.MAX_VALUE));
    }
}
