package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Stat;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Field;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TradeWalletTest {
    private void field(Character chr, String name, Object value) {
        try {
            Field field = Character.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(chr, value);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private Character wallet(long value) {
        Character chr = mock(Character.class, CALLS_REAL_METHODS);
        field(chr, "meso", new AtomicLong(value));
        field(chr, "petLock", new ReentrantLock());
        return chr;
    }

    @Test
    void walletChangesAfterQuoteNeverClearOrPartiallyCreditBalances() {
        Character a = wallet(100);
        Character b = wallet(Long.MAX_VALUE - 1);
        synchronized (a) {
            synchronized (b) {
                assertFalse(a.settleTrade(0, 7, () -> b.settleTrade(0, 2, () -> fail("overflow"))));
                assertEquals(100, a.getMeso());
                assertEquals(Long.MAX_VALUE - 1, b.getMeso());
                assertFalse(a.settleTrade(0, 7, () -> b.settleTrade(0, 1, () -> false)));
                assertEquals(100, a.getMeso());
                assertEquals(Long.MAX_VALUE - 1, b.getMeso());
                assertTrue(a.settleTrade(0, 7, () -> b.settleTrade(0, 1, () -> true)));
                assertEquals(107, a.getMeso());
                assertEquals(Long.MAX_VALUE, b.getMeso());
            }
        }
        verify(a, never()).updateSingleStat(eq(Stat.MESO), anyLong());
        verify(b, never()).updateSingleStat(eq(Stat.MESO), anyLong());
    }

    @Test
    void checksTheWholeDebitEvenWhenTheNetIsPositive() {
        Character a = wallet(8);
        Character b = wallet(Long.MAX_VALUE);
        synchronized (a) {
            synchronized (b) {
                assertFalse(a.settleTrade(9, 10, () -> fail("overspent quote")));
                assertFalse(a.settleTrade(8, 7, () -> b.settleTrade(7, 8, () -> fail("wallet full"))));
                assertEquals(8, a.getMeso());
                assertEquals(Long.MAX_VALUE, b.getMeso());
                assertTrue(a.settleTrade(8, 10, () -> b.settleTrade(10, 8, () -> true)));
                assertEquals(10, a.getMeso());
                assertEquals(Long.MAX_VALUE - 2, b.getMeso());
            }
        }
    }
}
