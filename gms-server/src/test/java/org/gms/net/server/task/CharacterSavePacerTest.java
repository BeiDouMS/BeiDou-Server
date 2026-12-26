package org.gms.net.server.task;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(30)
class CharacterSavePacerTest {
    @Test void countsExplicitAndPeriodicSavesWithoutDoubleChargingLastPass() {
        assertEquals(0, CharacterSavePacer.fullCount(0, 31, false));
        assertEquals(0, CharacterSavePacer.fullCount(1000, 0, false));
        assertEquals(1000, CharacterSavePacer.fullCount(1000, 1, false));
        assertEquals(2000, CharacterSavePacer.fullCount(1000, 5, false));
        assertEquals(2000, CharacterSavePacer.fullCount(1000, 11, false));
        assertEquals(3000, CharacterSavePacer.fullCount(1000, 12, false));
        assertEquals(4000, CharacterSavePacer.fullCount(1000, 31, false));
        assertEquals(31000, CharacterSavePacer.fullCount(1000, 31, true));
        assertThrows(IllegalArgumentException.class, () -> CharacterSavePacer.fullCount(-1, 10, false));
        assertThrows(ArithmeticException.class, () -> CharacterSavePacer.fullCount(Integer.MAX_VALUE, 5, true));
    }

    @Test void defaultAndWindowBudgetsReserveTimeForSchedulerAndCompletion() {
        var normal = new CharacterSavePacer();
        assertEquals(76_923_077L, normal.gapNanos(true));
        assertEquals(45_454_546L, normal.gapNanos(false));
        long planned = 4000 * normal.gapNanos(true) + 27000 * normal.gapNanos(false);
        assertTrue(planned > SECONDS.toNanos(1534) && planned < SECONDS.toNanos(1535));
        // 模拟系统以 15.625ms 粒度向上取整每次等待。实际调度和事务耗时仍由联测验证。
        long tick = 15_625_000L;
        long coarse = 4000 * Math.ceilDiv(normal.gapNanos(true), tick) * tick
                + 27000 * Math.ceilDiv(normal.gapNanos(false), tick) * tick;
        assertEquals(MILLISECONDS.toNanos(1_578_125L), coarse);
        assertTrue(coarse < SECONDS.toNanos(1861));
        long window = SECONDS.toNanos(61);
        var burst = CharacterSavePacer.forWindow(window, 5000, 2000);
        long cost = 2000 * burst.gapNanos(true) + 3000 * burst.gapNanos(false);
        assertTrue(cost >= window * 93 / 100 && cost <= window * 93 / 100 + 5000);
        assertTrue(burst.gapNanos(true) > burst.gapNanos(false));
        assertThrows(IllegalArgumentException.class, () -> CharacterSavePacer.perSecond(0, 19));
        assertThrows(IllegalArgumentException.class, () -> CharacterSavePacer.forWindow(1, 1, 2));
        assertThrows(IllegalArgumentException.class, () -> CharacterSavePacer.forWindow(0, 1, 1));
    }

    @Test void fourWorkersShareOneClockAndAStallCannotBankCatchUpSlots() throws Exception {
        record Admission(long start, boolean full) {}
        // 前一任务 close 会 signalAll 唤醒所有等待者，提前唤醒也不能缩短放行间隔。
        var pacer = CharacterSavePacer.perSecond(75, 125);
        try (var first = pacer.acquire(true, () -> false)) {
            assertNotNull(first);
        }
        // 超过多个完整间隔，背压解除后仍应按实际放行时刻分散保存。
        MILLISECONDS.sleep(80);
        var starts = new ArrayList<Admission>();
        var ready = new CountDownLatch(4);
        try (var workers = Executors.newFixedThreadPool(4)) {
            var calls = new ArrayList<Callable<Void>>();
            for (int n = 0; n < 4; n++) {
                boolean full = n < 2;
                calls.add(() -> {
                    ready.countDown();
                    assertTrue(ready.await(5, SECONDS));
                    for (int i = 0; i < 4; i++) {
                        try (var slot = pacer.acquire(full, () -> false)) {
                            synchronized (starts) {
                                starts.add(new Admission(slot.admittedNanos(), full));
                            }
                        }
                    }
                    return null;
                });
            }
            for (var result : workers.invokeAll(calls, 12, SECONDS)) result.get();
        }
        assertEquals(16, starts.size());
        starts.sort(Comparator.comparingLong(Admission::start));
        for (int i = 1; i < starts.size(); i++) {
            var previous = starts.get(i - 1);
            assertTrue(starts.get(i).start() - previous.start() >= pacer.gapNanos(previous.full()));
        }
    }

    @Test void fullWaitersDoNotBlockIncrementalWorkAndCancellationDoesNotLeakCapacity() throws Exception {
        var pacer = CharacterSavePacer.perSecond(1000, 1500);
        var cancel = new AtomicBoolean();
        var waiting = new CountDownLatch(1);
        try (var workers = Executors.newSingleThreadExecutor();
             var one = pacer.acquire(true, () -> false);
             var two = pacer.acquire(true, () -> false)) {
            var queued = workers.submit(() -> pacer.acquire(true, () -> {
                waiting.countDown();
                return cancel.get();
            }));
            try {
                assertTrue(waiting.await(5, SECONDS));
                try (var delta = pacer.acquire(false, () -> false)) {
                    assertNotNull(delta);
                    assertFalse(queued.isDone());
                }
            } finally {
                cancel.set(true);
            }
            assertNull(queued.get(5, SECONDS));
            one.close();
            one.close();
            try (var replacement = pacer.acquire(true, () -> false)) {
                assertNotNull(replacement);
            }
            assertNotNull(two);
        }
    }
}
