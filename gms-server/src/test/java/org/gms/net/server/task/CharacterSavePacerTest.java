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
        assertEquals(125_000_000L, normal.gapNanos(true));
        assertEquals(78_125_000L, normal.gapNanos(false, true, 0));
        for (int i = 0; i < 8; i++) {
            assertEquals(i % 4 == 3 ? 46_875_000L : 31_250_000L, normal.gapNanos(false, false, i));
        }
        // 4 轮完整、1 轮重建容器基线、26 轮普通增量。极短窗口没有额外轮间等待。
        long planned = normal.passOffsetNanos(1, 1000, 31, 30, false) + 1000 * normal.gapNanos(true);
        long fullPass = SECONDS.toNanos(125);
        assertEquals(1_492_187_500_000L, planned);
        assertEquals(fullPass, normal.passOffsetNanos(1, 1000, 31, 1, false));
        assertEquals(fullPass + MILLISECONDS.toNanos(78_125), normal.passOffsetNanos(1, 1000, 31, 2, false));
        assertEquals(fullPass, normal.passOffsetNanos(1, 1000, 2, 1, false));
        assertEquals(2 * fullPass, normal.passOffsetNanos(1, 1000, 3, 2, true));
        // 每轮 3 人时，第四个普通增量位于下一轮，前缀成本不能每轮重新起算。
        assertEquals(703_125_000L, normal.passOffsetNanos(1, 3, 5, 3, false));
        assertEquals(812_500_000L, normal.passOffsetNanos(1, 3, 5, 4, false));
        long window = SECONDS.toNanos(61);
        var burst = CharacterSavePacer.forWindow(window, 5000, 2000);
        long cost = 2000 * burst.gapNanos(true) + 3000 * burst.gapNanos(false);
        assertTrue(cost >= window * 93 / 100 && cost <= window * 93 / 100 + 5000);
        assertTrue(burst.gapNanos(true) > burst.gapNanos(false));
        assertEquals(burst.gapNanos(false), burst.gapNanos(false, true, 0));
        assertEquals(burst.gapNanos(false), burst.gapNanos(false, false, 3));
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

    @Test void mixedCostsUseOneClockWithoutMovingTheDeltaCycleOnCancellationOrHeavySaves() throws Exception {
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
            assertTrue(full - warmup >= 78_125_000L);
        }
        long previous = full;
        for (long minGap : new long[]{125_000_000L, 31_250_000L, 24_000_000L, 34_875_000L}) {
            try (var slot = pacer.acquire(false, false, () -> false)) {
                assertTrue(slot.admittedNanos() - previous >= minGap);
                previous = slot.admittedNanos();
            }
        }
    }

    @Test void heavyAdmissionsStayWithinSlidingSecondLimits() throws Exception {
        var pacer = new CharacterSavePacer();
        for (boolean full : new boolean[]{true, false}) {
            int limit = full ? 8 : 13;
            assertTrue(limit * pacer.gapNanos(full, !full, 0) >= SECONDS.toNanos(1));
            long[] times = new long[limit + 3];
            for (int i = 0; i < times.length; i++) {
                try (var slot = pacer.acquire(full, !full, () -> false)) {
                    times[i] = slot.admittedNanos();
                }
                if (i >= limit) assertTrue(times[i] - times[i - limit] >= SECONDS.toNanos(1));
            }
        }
        // 显式设置的独立节奏不跟随默认值迁移。
        assertEquals(100_000_000L, CharacterSavePacer.perSecond(10, 20).gapNanos(true));
    }

    @Test void normalDeltasCannotBankCreditsOrStartThirtyInAnySlidingSecond() throws Exception {
        var pacer = new CharacterSavePacer();
        // 即使从任意相位起算，30 个启动时刻之间的 29 段间隔也必定跨过一秒。
        for (int phase = 0; phase < 4; phase++) {
            long total = 0;
            for (int i = 0; i < 29; i++) total += pacer.gapNanos(false, false, phase + i);
            assertTrue(total >= SECONDS.toNanos(1));
        }
        try (var first = pacer.acquire(false, () -> false)) {
            assertNotNull(first);
        }
        MILLISECONDS.sleep(160);
        long previous = 0;
        for (int i = 0; i < 5; i++) {
            try (var slot = pacer.acquire(false, () -> false)) {
                if (i > 0) {
                    long target = pacer.gapNanos(false, false, i);
                    long minimum = i == 1 ? target : Math.max(MILLISECONDS.toNanos(24), target - MILLISECONDS.toNanos(12));
                    assertTrue(slot.admittedNanos() - previous >= minimum);
                }
                previous = slot.admittedNanos();
            }
        }
    }

    private static final class LateClock implements CharacterSavePacer.Clock {
        long now;
        long late;
        int delays;

        @Override public long now() { return now; }

        @Override public void sleep(long nanos) {
            now += nanos;
            // 只在最后一段睡眠后注入固定的调度误差，中间的 30ms 取消轮询不重复计费。
            if (nanos < MILLISECONDS.toNanos(30)) {
                now += late;
                delays++;
            }
        }
    }

    @Test void fullWindowUsesRealStartsEvenWhenTheFirstLateWakeLeavesTheWindow() throws Exception {
        var clock = new LateClock();
        long origin = clock.now = Long.MAX_VALUE - MILLISECONDS.toNanos(10);
        var pacer = new CharacterSavePacer(clock);
        // 第 2 次实到 142ms，第 3 次折抵 12ms。若只看相邻间隔，第 10 次会在
        // 1130ms 提前开始，落入从 142ms 算起的同一秒，故必须等到 1142ms。
        long[] expectedMs = {0, 142, 255, 380, 505, 630, 755, 880, 1005, 1142, 1267};
        for (int i = 0; i < expectedMs.length; i++) {
            clock.late = MILLISECONDS.toNanos(i == 1 ? 17 : 0);
            if (i == 9) assertNull(pacer.acquire(true, () -> true));
            try (var slot = pacer.acquire(true, i % 2 == 0, () -> false)) {
                assertEquals(MILLISECONDS.toNanos(expectedMs[i]), slot.admittedNanos() - origin);
            }
        }
    }

    @Test void rollingLimitsSurviveChangingJitterAndHeavyWorkNeverLendsToOtherClasses() throws Exception {
        var clock = new LateClock();
        var pacer = new CharacterSavePacer(clock);
        long previous = 0;
        for (boolean full : new boolean[]{true, false}) {
            int limit = full ? 8 : 13;
            long target = full ? 125_000_000L : 78_125_000L;
            long[] recent = new long[limit];
            for (int i = 0; i < 1000; i++) {
                clock.late = MILLISECONDS.toNanos(i < 64 ? 17 : i % 23 == 0 ? 350 : i % 19);
                try (var slot = pacer.acquire(full, !full, () -> false)) {
                    long at = slot.admittedNanos();
                    if (i > 0) assertTrue(at - previous >= target - MILLISECONDS.toNanos(12));
                    if (i >= limit) assertTrue(at - recent[i % limit] >= SECONDS.toNanos(1));
                    if (full && i >= 9 && i < 64) {
                        // 同样每次迟醒 17ms，连续 8 段从 1136ms 降为 1040ms，并未多放行。
                        assertEquals(MILLISECONDS.toNanos(1040), at - recent[i % limit]);
                    }
                    recent[i % limit] = previous = at;
                }
            }
            // 最后一次有迟醒也不能压缩下一类工作之前的名义间隔。
            clock.late = 0;
            try (var other = pacer.acquire(false, () -> false)) {
                assertEquals(target, other.admittedNanos() - previous);
            }
        }
    }

    @Test void delayedWakesStayBoundedAcrossAllThirtyOneThousandAdmissions() throws Exception {
        var clock = new LateClock();
        clock.late = MILLISECONDS.toNanos(17);
        var pacer = new CharacterSavePacer(clock);
        long window = SECONDS.toNanos(1861);
        long[] recent = new long[29];
        long previous = 0;
        long nominal = 0;
        int full = 0, warmup = 0, ordinary = 0;
        for (int pass = 0; pass < 31; pass++) {
            clock.now = Math.max(clock.now, pacer.passOffsetNanos(window, 1000, 31, pass, false));
            for (int player = 0; player < 1000; player++) {
                boolean heavy = pass % 10 == 0;
                boolean rebuild = pass == 1;
                try (var slot = pacer.acquire(heavy, rebuild, () -> false)) {
                    long at = slot.admittedNanos();
                    if (nominal != 0) {
                        long gap = at - previous;
                        if (nominal >= 78_125_000L) {
                            // 进入重写轮后的首段按原速，连续迟醒才允许折抵，跨轮换类恢复原速。
                            long correction = player >= 2 && (heavy || rebuild) ? 12_000_000L : 0;
                            assertEquals(nominal + clock.late - correction, gap);
                        } else assertTrue(gap >= Math.max(24_000_000L, nominal - 12_000_000L) + clock.late);
                    }
                    previous = at;
                    nominal = pacer.gapNanos(heavy, rebuild, ordinary);
                    if (heavy) full++;
                    else if (rebuild) warmup++;
                    else {
                        int index = ordinary % recent.length;
                        if (ordinary >= recent.length) assertTrue(at - recent[index] >= SECONDS.toNanos(1));
                        recent[index] = at;
                        ordinary++;
                    }
                }
            }
        }
        assertEquals(4000, full);
        assertEquals(1000, warmup);
        assertEquals(26_000, ordinary);
        assertEquals(30_999, clock.delays);
        // 同样的 17ms 误差若永久后移，最后一次启动已超过原战斗及收尾窗口。
        assertTrue(1_492_187_500_000L - nominal + clock.delays * clock.late > SECONDS.toNanos(2011));
        assertTrue(clock.now < window - SECONDS.toNanos(120));
    }

    @Test void aSingleStallNeverFundsMultipleShortGapsOrCrossesHeavyWork() throws Exception {
        var clock = new LateClock();
        clock.now = Long.MAX_VALUE - MILLISECONDS.toNanos(1);
        var pacer = new CharacterSavePacer(clock);
        long previous;
        try (var first = pacer.acquire(false, () -> false)) {
            previous = first.admittedNanos();
        }
        // 普通增量首次迟醒 2s，跨 nanoTime 回绕。只允许下一段缩至 24ms。
        clock.late = SECONDS.toNanos(2);
        for (long expected : new long[]{2_031_250_000L, 24_000_000L, 31_250_000L, 46_875_000L}) {
            try (var slot = pacer.acquire(false, () -> false)) {
                assertEquals(expected, slot.admittedNanos() - previous);
                previous = slot.admittedNanos();
                clock.late = 0;
            }
        }
        clock.late = MILLISECONDS.toNanos(17);
        try (var heavy = pacer.acquire(true, () -> false)) {
            previous = heavy.admittedNanos();
        }
        try (var first = pacer.acquire(false, () -> false)) {
            assertEquals(142_000_000L, first.admittedNanos() - previous);
            previous = first.admittedNanos();
        }
        clock.late = 0;
        try (var second = pacer.acquire(false, () -> false)) {
            assertEquals(31_250_000L, second.admittedNanos() - previous);
        }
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
                next += pacer.gapNanos(pass % 10 == 0, pass == 1, i) + MILLISECONDS.toNanos(delay);
            }
        }
        assertEquals(1_822_187_500_000L, next);
        assertTrue(window - next >= SECONDS.toNanos(38));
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
                long gap = pacer.gapNanos(pass % 10 == 0, pass == 1, i);
                next += Math.ceilDiv(gap, tick) * tick + MILLISECONDS.toNanos(8);
                completed++;
            }
        }
        assertEquals(31_000, completed);
        assertEquals(1_740_187_500_000L, next);
        assertTrue(window - next >= SECONDS.toNanos(120));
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
