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
        assertEquals(111_111_112L, normal.gapNanos(true));
        assertEquals(62_500_000L, normal.gapNanos(false, true, false));
        assertEquals(31_250_000L, normal.gapNanos(false, false, false));
        assertEquals(46_875_000L, normal.gapNanos(false, false, true));
        // 4 轮完整、1 轮重建容器基线、26 轮普通增量。极短窗口没有额外轮间等待。
        long planned = normal.passOffsetNanos(1, 1000, 31, 30, false) + 1000 * normal.gapNanos(true);
        long fullPass = 111_111_112_000L;
        assertEquals(4 * fullPass + MILLISECONDS.toNanos(1_078_125), planned);
        assertEquals(fullPass, normal.passOffsetNanos(1, 1000, 31, 1, false));
        assertEquals(fullPass + MILLISECONDS.toNanos(62_500), normal.passOffsetNanos(1, 1000, 31, 2, false));
        assertEquals(fullPass, normal.passOffsetNanos(1, 1000, 2, 1, false));
        assertEquals(2 * fullPass, normal.passOffsetNanos(1, 1000, 3, 2, true));
        // 人数为奇数，普通增量的长短间隔跨轮交替，不因周期校正而重置。
        assertEquals(204_861_112L, normal.passOffsetNanos(1, 1, 5, 3, false));
        assertEquals(251_736_112L, normal.passOffsetNanos(1, 1, 5, 4, false));
        long window = SECONDS.toNanos(61);
        var burst = CharacterSavePacer.forWindow(window, 5000, 2000);
        long cost = 2000 * burst.gapNanos(true) + 3000 * burst.gapNanos(false);
        assertTrue(cost >= window * 93 / 100 && cost <= window * 93 / 100 + 5000);
        assertTrue(burst.gapNanos(true) > burst.gapNanos(false));
        assertEquals(burst.gapNanos(false), burst.gapNanos(false, true, false));
        assertEquals(burst.gapNanos(false), burst.gapNanos(false, false, true));
        assertThrows(IllegalArgumentException.class, () -> CharacterSavePacer.perSecond(0, 19));
        assertThrows(IllegalArgumentException.class, () -> CharacterSavePacer.forWindow(1, 1, 2));
        assertThrows(IllegalArgumentException.class, () -> CharacterSavePacer.forWindow(0, 1, 1));
    }

    @Test void passStartsRespectPeriodicFullSavesAndDoNotRaiseTheAdmissionRate() {
        var pacer = CharacterSavePacer.perSecond(10, 20);
        long window = SECONDS.toNanos(100);
        assertEquals(0, pacer.passOffsetNanos(window, 10, 12, 0, false));
        // 12 轮的第 0、10、11 轮均为完整存档，其他轮的预算是它们的一半。
        // 120 个任务各预留 8ms，在 93s 中扣除 960ms 后再按 15 份分配。
        long half = MILLISECONDS.toNanos(6136);
        assertEquals(2 * half, pacer.passOffsetNanos(window, 10, 12, 1, false));
        assertEquals(11 * half, pacer.passOffsetNanos(window, 10, 12, 10, false));
        assertEquals(13 * half, pacer.passOffsetNanos(window, 10, 12, 11, false));
        assertEquals(MILLISECONDS.toNanos(30_920), pacer.passOffsetNanos(window, 10, 3, 1, true));
        assertEquals(0, pacer.passOffsetNanos(window, 1, 1, 0, true));
        // 太短的窗口不插入额外等待，也不能压缩实际放行成本。
        assertEquals(MILLISECONDS.toNanos(6500), pacer.passOffsetNanos(1, 10, 12, 11, false));
        assertThrows(IllegalArgumentException.class, () -> pacer.passOffsetNanos(0, 10, 12, 0, false));
        assertThrows(IllegalArgumentException.class, () -> pacer.passOffsetNanos(window, 0, 12, 0, false));
        assertThrows(IllegalArgumentException.class, () -> pacer.passOffsetNanos(window, 10, 12, 12, false));
        assertThrows(IllegalArgumentException.class, () -> pacer.passOffsetNanos(window, 10, 12, -1, false));
        assertThrows(ArithmeticException.class, () -> pacer.passOffsetNanos(window, Integer.MAX_VALUE, 2, 1, false));
    }

    @Test void mixedCostsUseOneClockWithoutMovingTheDeltaPairOnCancellationOrHeavySaves() throws Exception {
        var pacer = new CharacterSavePacer();
        long first;
        try (var slot = pacer.acquire(false, false, () -> false)) {
            first = slot.admittedNanos();
        }
        assertNull(pacer.acquire(false, false, () -> true));
        long warmup;
        try (var slot = pacer.acquire(false, true, () -> false)) {
            warmup = slot.admittedNanos();
            assertTrue(warmup - first >= 31_250_000L);
        }
        long full;
        try (var slot = pacer.acquire(true, true, () -> false)) {
            full = slot.admittedNanos();
            assertTrue(full - warmup >= 62_500_000L);
        }
        long second;
        try (var slot = pacer.acquire(false, false, () -> false)) {
            second = slot.admittedNanos();
            assertTrue(second - full >= 111_111_112L);
        }
        try (var slot = pacer.acquire(false, false, () -> false)) {
            assertTrue(slot.admittedNanos() - second >= 46_875_000L);
        }
    }

    @Test void fullSaveAdmissionsStayWithinNineAcrossSecondBoundaries() throws Exception {
        var pacer = new CharacterSavePacer();
        // 即使定时器恰好准点，第十次也不能因纳秒除法截断而挤入同一个滑动秒。
        assertTrue(9 * pacer.gapNanos(true) >= SECONDS.toNanos(1));
        long[] times = new long[12];
        for (int i = 0; i < times.length; i++) {
            try (var slot = pacer.acquire(true, () -> false)) {
                times[i] = slot.admittedNanos();
            }
            if (i >= 9) assertTrue(times[i] - times[i - 9] >= SECONDS.toNanos(1));
        }
        // 显式设置的独立节奏不跟随默认值迁移。
        assertEquals(100_000_000L, CharacterSavePacer.perSecond(10, 20).gapNanos(true));
    }

    @Test void denseWindowKeepsEnoughTimeForLateDatabaseContention() {
        var pacer = new CharacterSavePacer();
        long window = SECONDS.toNanos(1861);
        long next = 0;
        for (int pass = 0; pass < 31; pass++) {
            long due = pacer.passOffsetNanos(window, 1000, 31, pass, false);
            // 在新节流间隔上叠加额外开销。完整每人 7ms，首次增量 8ms，后段 8 轮增量各 30ms。
            long delay = pass % 10 == 0 ? 7 : pass == 1 ? 8 : pass < 22 ? 3 : 30;
            next = Math.max(next, due);
            for (int i = 0; i < 1000; i++) {
                next += pacer.gapNanos(pass % 10 == 0, pass == 1, i % 2 == 1) + MILLISECONDS.toNanos(delay);
            }
        }
        assertEquals(1_852_569_448_000L, next);
        assertTrue(window - next >= SECONDS.toNanos(8));
    }

    @Test void thousandPlayersHaveRoomForTimerRoundingAndDelayedCompletion() {
        // 确定性调度模型，不在单测中真实等待半小时。实际 JDBC 及调度延迟仍以联测为准。
        var pacer = new CharacterSavePacer();
        int players = 1000;
        int passes = 31;
        long window = SECONDS.toNanos(1861);
        long tick = 15_625_000L;
        long next = 0;
        long previous = -1;
        int completed = 0;
        for (int pass = 0; pass < passes; pass++) {
            long offset = pacer.passOffsetNanos(window, players, passes, pass, false);
            assertTrue(offset > previous);
            previous = offset;
            if (pass == passes - 1) {
                // 旧排法最后一整轮仅剩约 92 秒，必须多留出可吸收累积延迟的余量。
                assertTrue(window - offset >= SECONDS.toNanos(200));
            }
            next = Math.max(next, offset);
            // 每次都按 Windows 粗时钟向上取整，再模拟额外 8ms 调度开销，绝不追赶。
            for (int i = 0; i < players; i++) {
                long gap = pacer.gapNanos(pass % 10 == 0, pass == 1, i % 2 == 1);
                next += Math.ceilDiv(gap, tick) * tick + MILLISECONDS.toNanos(8);
                completed++;
            }
        }
        assertEquals(31_000, completed);
        assertEquals(MILLISECONDS.toNanos(1_826_125L), next);
        assertTrue(window - next >= SECONDS.toNanos(30));
    }

    @Test void fourWorkersShareOneClockAndAStallCannotBankCatchUpSlots() throws Exception {
        record Admission(long start, boolean full) {}
        // 交接、提前唤醒或暂停后恢复都不能缩短放行间隔。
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

    @Test void saturatedMixedWorkRetainsBoundedCapacityAndReleasesOneSlot() throws Exception {
        var pacer = CharacterSavePacer.perSecond(1000, 1500);
        var waiting = new CountDownLatch(1);
        var held = new ArrayList<CharacterSavePacer.Slot>();
        try (var worker = Executors.newSingleThreadExecutor()) {
            try {
                for (int n = 0; n < 8; n++) held.add(pacer.acquire(n < 4, () -> false));
                var ninth = worker.submit(() -> {
                    try (var slot = pacer.acquire(false, () -> {
                        waiting.countDown();
                        return false;
                    })) {
                        return slot != null;
                    }
                });
                assertTrue(waiting.await(5, SECONDS));
                assertFalse(ninth.isDone());
                held.getFirst().close();
                assertTrue(ninth.get(5, SECONDS));
            } finally {
                held.forEach(CharacterSavePacer.Slot::close);
            }
        }
    }

    @Test void interruptBeforeImmediateAdmissionAlsoLeavesEveryPermitAvailable() throws Exception {
        var pacer = CharacterSavePacer.perSecond(1000, 1500);
        try (var worker = Executors.newSingleThreadExecutor()) {
            worker.submit(() -> {
                assertThrows(InterruptedException.class, () -> pacer.acquire(false, () -> {
                    Thread.currentThread().interrupt();
                    return false;
                }));
                assertFalse(Thread.currentThread().isInterrupted());
                var held = new ArrayList<CharacterSavePacer.Slot>();
                try {
                    for (int i = 0; i < CharacterSavePacer.MAX_IN_FLIGHT; i++) {
                        held.add(pacer.acquire(false, () -> false));
                    }
                } finally {
                    held.forEach(CharacterSavePacer.Slot::close);
                }
                return null;
            }).get(5, SECONDS);
        }
    }

    @Test void interruptDuringTimedWaitDoesNotLeakLockOrReserveAnAdmission() throws Exception {
        var pacer = CharacterSavePacer.perSecond(1, 20);
        var timing = new CountDownLatch(2);
        var interrupted = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2);
             var first = pacer.acquire(true, () -> false)) {
            var head = workers.submit(() -> {
                try (var unexpected = pacer.acquire(false, () -> {
                    timing.countDown();
                    return false;
                })) {
                    fail("Interrupted consumer must not take the slot");
                } catch (InterruptedException expected) {
                    interrupted.countDown();
                }
            });
            assertTrue(timing.await(5, SECONDS));
            var follower = workers.submit(() -> {
                try (var next = pacer.acquire(false, () -> false)) {
                    return next.admittedNanos();
                }
            });
            assertTrue(head.cancel(true));
            assertTrue(interrupted.await(5, SECONDS));
            assertTrue(follower.get(5, SECONDS) - first.admittedNanos() >= pacer.gapNanos(true));
        }
    }

    @Test void interruptedHeadHandsItsTurnToTheNextWaiter() throws Exception {
        var pacer = CharacterSavePacer.perSecond(1000, 1500);
        var headWaiting = new CountDownLatch(1);
        var nextWaiting = new CountDownLatch(1);
        var interrupted = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2);
             var one = pacer.acquire(true, () -> false);
             var two = pacer.acquire(true, () -> false);
             var three = pacer.acquire(true, () -> false);
             var four = pacer.acquire(true, () -> false)) {
            var head = workers.submit(() -> {
                try (var unused = pacer.acquire(true, () -> {
                    headWaiting.countDown();
                    return false;
                })) {
                    fail();
                } catch (InterruptedException expected) {
                    interrupted.countDown();
                }
            });
            assertTrue(headWaiting.await(5, SECONDS));
            var follower = workers.submit(() -> {
                try (var slot = pacer.acquire(true, () -> {
                    nextWaiting.countDown();
                    return false;
                })) {
                    return slot != null;
                }
            });
            assertTrue(nextWaiting.await(5, SECONDS));
            assertTrue(head.cancel(true));
            assertTrue(interrupted.await(5, SECONDS));
            assertFalse(follower.isDone());
            one.close();
            assertTrue(follower.get(5, SECONDS));
        }
        try (var again = pacer.acquire(true, () -> false)) {
            assertNotNull(again);
        }
    }

    @Test void fullWaitersDoNotBlockIncrementalWorkAndCancellationDoesNotLeakCapacity() throws Exception {
        var pacer = CharacterSavePacer.perSecond(1000, 1500);
        var cancel = new AtomicBoolean();
        var waiting = new CountDownLatch(1);
        try (var workers = Executors.newSingleThreadExecutor();
             var one = pacer.acquire(true, () -> false);
             var two = pacer.acquire(true, () -> false);
             var three = pacer.acquire(true, () -> false);
             var four = pacer.acquire(true, () -> false)) {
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
