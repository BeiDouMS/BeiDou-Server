package org.gms.server.maps;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelConfig;
import io.netty.channel.ChannelFuture;
import io.netty.channel.embedded.EmbeddedChannel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.atomic.AtomicReference;

import static java.util.concurrent.TimeUnit.MILLISECONDS;
import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Timeout(20)
class LoadDispatchTest {
    private static final long START = SECONDS.toNanos(5);
    private final AtomicLong clock = new AtomicLong(START);
    private final AtomicReference<Throwable> failure = new AtomicReference<>();
    private final AtomicBoolean stopped = new AtomicBoolean();

    @Test void aBackloggedReaderYieldsAfterOneChunkAndRemainsBounded() {
        var allocator = EncryptedLoadClient.fairReads();
        assertEquals(1, allocator.maxMessagesPerRead());
        var handle = allocator.newHandle();
        var config = mock(ChannelConfig.class);
        when(config.isAutoRead()).thenReturn(true);
        for (int i = 0; i < 16; i++) {
            handle.reset(config);
            int size = handle.guess();
            assertTrue(size >= 512 && size <= 16384);
            handle.attemptedBytesRead(size);
            handle.lastBytesRead(size);
            handle.incMessagesRead(1);
            assertFalse(handle.continueReading());
            handle.readComplete();
        }
        assertEquals(16384, handle.guess());
    }

    @Test void onlyExplicitOneMillisecondSlotsUsePreciseDispatch() {
        assertTrue(LoadDispatch.usePreciseClock(true, 1000, SECONDS.toNanos(1)));
        assertFalse(LoadDispatch.usePreciseClock(false, 1000, SECONDS.toNanos(1)));
        assertFalse(LoadDispatch.usePreciseClock(true, 8, SECONDS.toNanos(1)));
        assertFalse(LoadDispatch.usePreciseClock(true, 1000, SECONDS.toNanos(2)));
    }

    private LoadDispatch precise(int count) {
        return new LoadDispatch(1000, START, SECONDS.toNanos(1), new long[count], new AtomicLongArray(count),
                null, failure, stopped::get, () -> clock.getAndAdd(10_000), nanos -> fail("Unexpected park"), true);
    }

    @Test void boundedRingCoversEncoderStallDuringRecoveryAndWrapsWithoutSubmittingEarly() throws Exception {
        int count = LoadDispatch.LOOKAHEAD * 4 + 1;
        var dispatch = precise(count);
        var full = new CountDownLatch(1);
        var refilling = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        var encoded = new AtomicInteger();
        var channel = new EmbeddedChannel();
        try (var worker = Executors.newSingleThreadExecutor()) {
            var producer = worker.submit(() -> {
                dispatch.encodeAhead(index -> {
                    if (index == LoadDispatch.LOOKAHEAD) {
                        refilling.countDown();
                        try {
                            assertTrue(resume.await(5, SECONDS));
                        } catch (InterruptedException interrupted) {
                            throw new AssertionError(interrupted);
                        }
                    }
                    ByteBuf frame = Unpooled.buffer(4).writeInt(index);
                    if (encoded.incrementAndGet() == LoadDispatch.LOOKAHEAD) full.countDown();
                    return frame;
                });
                return null;
            });
            try {
                assertTrue(full.await(3, SECONDS));
                assertEquals(LoadDispatch.LOOKAHEAD, encoded.get());
                assertEquals(0, dispatch.submitted());
                assertTrue(LoadDispatch.LOOKAHEAD < 1000);
                assertEquals(64, LoadDispatch.REFILL_BATCH);
                assertTrue(LoadDispatch.LOOKAHEAD - LoadDispatch.REFILL_BATCH >= LoadDispatch.CAPACITY
                        + Math.ceilDiv(MILLISECONDS.toNanos(400), LoadDispatch.REFILL));
                clock.addAndGet(MILLISECONDS.toNanos(120));
                for (int i = 0; i < count; i++) {
                    if (i == LoadDispatch.REFILL_BATCH) {
                        // 此时前 64 帧已提交，编码者持有新额度，但尚未生成第一个补充帧。
                        assertTrue(refilling.await(3, SECONDS));
                        clock.set(dispatch.due(i) + MILLISECONDS.toNanos(377));
                    }
                    if (i == LoadDispatch.LOOKAHEAD) {
                        long pausedAt = dispatch.due(LoadDispatch.REFILL_BATCH) + MILLISECONDS.toNanos(377);
                        assertTrue(clock.get() - pausedAt >= MILLISECONDS.toNanos(400));
                        assertEquals(LoadDispatch.LOOKAHEAD, encoded.get());
                        assertTrue(dispatch.pipelineMetrics().contains(" prepareWaits=0 "));
                        resume.countDown();
                    }
                    assertEquals(START + MILLISECONDS.toNanos(i), dispatch.due(i));
                    dispatch.submit(i, channel, dispatch.nextFrame(i));
                    ByteBuf sent = channel.readOutbound();
                    try {
                        assertEquals(i, sent.readInt());
                    } finally {
                        sent.release();
                    }
                }
                producer.get(3, SECONDS);
                dispatch.verifySchedule();
                assertEquals(count, dispatch.submitted());
                assertEquals(count, encoded.get());
            } finally {
                resume.countDown();
                dispatch.closePrepared();
            }
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test void stoppingBeforeFirstSubmissionReleasesFullRingAndUnblocksProducer() throws Exception {
        var dispatch = precise(LoadDispatch.LOOKAHEAD + 1);
        var frames = new ByteBuf[LoadDispatch.LOOKAHEAD];
        var full = new CountDownLatch(1);
        try (var worker = Executors.newSingleThreadExecutor()) {
            var producer = worker.submit(() -> assertThrows(IOException.class, () -> dispatch.encodeAhead(index -> {
                frames[index] = Unpooled.buffer(4).writeInt(index);
                if (index == frames.length - 1) full.countDown();
                return frames[index];
            })));
            try {
                assertTrue(full.await(3, SECONDS));
                assertEquals(0, dispatch.submitted());
            } finally {
                dispatch.closePrepared();
            }
            producer.get(3, SECONDS);
            for (var frame : frames) assertEquals(0, frame.refCnt());
        }
    }

    @Test void cancellationWhileEncoderOwnsTheLastFrameReleasesEverySlotOnce() throws Exception {
        var dispatch = precise(3);
        var frames = new ByteBuf[3];
        var producing = new CountDownLatch(1);
        var finish = new CountDownLatch(1);
        try (var worker = Executors.newSingleThreadExecutor()) {
            var producer = worker.submit(() -> assertThrows(IOException.class, () ->
                    dispatch.encodeAhead(index -> {
                        frames[index] = Unpooled.buffer(4).writeInt(index);
                        if (index == 2) {
                            producing.countDown();
                            try {
                                assertTrue(finish.await(3, SECONDS));
                            } catch (InterruptedException interrupted) {
                                throw new AssertionError(interrupted);
                            }
                        }
                        return frames[index];
                    })));
            try {
                assertTrue(producing.await(3, SECONDS));
                dispatch.closePrepared();
            } finally {
                finish.countDown();
            }
            producer.get(3, SECONDS);
            dispatch.closePrepared();
            for (var frame : frames) assertEquals(0, frame.refCnt());
            assertThrows(IOException.class, () -> dispatch.nextFrame(0));
        }
    }

    @Test void failedEncoderDoesNotSubmitItsPrefixOrLeakItsBufferedFrame() {
        var dispatch = precise(2);
        var frame = Unpooled.buffer(4).writeInt(0);
        var problem = assertThrows(IllegalStateException.class, () -> dispatch.encodeAhead(index -> {
            if (index == 1) throw new IllegalStateException();
            return frame;
        }));
        failure.set(problem);
        assertThrows(IOException.class, () -> dispatch.nextFrame(0));
        dispatch.closePrepared();
        assertEquals(0, frame.refCnt());
        assertEquals(0, dispatch.submitted());
    }

    @Test void preciseRecoveryUsesBoundedCreditWithoutCoarseTimerOrShiftingDeadlines() throws Exception {
        int count = 1400;
        var lag = new long[count];
        var sent = new AtomicLongArray(count);
        var schedule = new LoadDispatch(1000, START, SECONDS.toNanos(1), lag, sent, null, failure,
                stopped::get, () -> clock.getAndAdd(10_000), nanos -> fail("Unexpected park: " + nanos), true);
        assertEquals(Thread.NORM_PRIORITY + 2, schedule.writerPriority());
        var channel = new EmbeddedChannel();
        try {
            for (int i = 0; i < count; i++) {
                if (i == 64) clock.addAndGet(MILLISECONDS.toNanos(350));
                schedule.submit(i, channel, Unpooled.buffer(4).writeInt(i));
                assertEquals(START + MILLISECONDS.toNanos(i), schedule.due(i));
                assertEquals(sent.get(i) - schedule.due(i), lag[i]);
                if (i >= 64 + LoadDispatch.CAPACITY) {
                    assertTrue(sent.get(i) - sent.get(64) >= (i - 64 - LoadDispatch.CAPACITY + 1) * LoadDispatch.REFILL);
                }
                if (i >= LoadDispatch.BURST) {
                    assertTrue(sent.get(i) - sent.get(i - LoadDispatch.BURST) >= LoadDispatch.WINDOW);
                }
            }
            assertTrue(lag[64] >= MILLISECONDS.toNanos(349));
            assertTrue(schedule.progressMetrics().contains("gapsAtLeast10ms=1 "));
            assertTrue(schedule.progressMetrics().contains("pendingCreditWaits=0 "));
            assertTrue(sent.get(79) - sent.get(64) < LoadDispatch.REFILL);
            assertTrue(sent.get(80) - sent.get(64) >= LoadDispatch.REFILL);
            assertTrue(lag[620] >= MILLISECONDS.toNanos(60));
            schedule.verifySchedule();
            long original = sent.get(80);
            sent.set(80, sent.get(79)); // 第 17 帧被提前，尚未补足额度。
            assertThrows(AssertionError.class, schedule::verifySchedule);
            sent.set(80, original);
            original = sent.get(96);
            long premature = sent.get(95) + LoadDispatch.REFILL;
            assertTrue(premature - sent.get(64) < LoadDispatch.WINDOW);
            sent.set(96, premature); // 第 33 帧有补发额度，仍受滑动窗口限制。
            assertThrows(AssertionError.class, schedule::verifySchedule);
            sent.set(96, original);
            schedule.verifySchedule();
            assertTrue(lag[1000] < MILLISECONDS.toNanos(1));
            assertEquals(count, schedule.submitted());
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test void originalClockSurvivesRepeatedFourMillisecondSchedulingGaps() throws Exception {
        int count = 3000;
        var lag = new long[count];
        var sent = new AtomicLongArray(count);
        // 每 6ms 只有 2ms 可以运行。若强制相邻帧间隔 0.5ms，一轮只能补发 4 帧。
        var schedule = new LoadDispatch(1000, START, SECONDS.toNanos(1), lag, sent, null, failure,
                stopped::get, () -> {
                    if ((clock.get() - START) % MILLISECONDS.toNanos(6) == MILLISECONDS.toNanos(2)) {
                        clock.addAndGet(MILLISECONDS.toNanos(4));
                    }
                    return clock.getAndAdd(10_000);
                }, nanos -> fail("Unexpected park: " + nanos), true);
        var channel = new EmbeddedChannel();
        try {
            for (int i = 0; i < count; i++) {
                schedule.submit(i, channel, Unpooled.buffer(4).writeInt(i));
                assertTrue(lag[i] >= 0 && lag[i] < MILLISECONDS.toNanos(5));
            }
            assertTrue(lag[2] >= MILLISECONDS.toNanos(4));
            assertEquals(count, schedule.submitted());
            schedule.verifySchedule();
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test void preciseTimelineCanCrossTheNanoTimeSignBoundary() throws Exception {
        long origin = Long.MAX_VALUE - MILLISECONDS.toNanos(19);
        clock.set(origin);
        var sent = new AtomicLongArray(100);
        var schedule = new LoadDispatch(1000, origin, SECONDS.toNanos(1), new long[100], sent, null,
                failure, stopped::get, () -> clock.getAndAdd(10_000), nanos -> fail("Unexpected park"), true);
        var channel = new EmbeddedChannel();
        try {
            for (int i = 0; i < 100; i++) {
                if (i == 10) clock.addAndGet(MILLISECONDS.toNanos(30));
                schedule.submit(i, channel, Unpooled.buffer(4).writeInt(i));
            }
            assertTrue(sent.get(0) > 0 && sent.get(99) < 0);
            schedule.verifySchedule();
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test void absoluteOffsetsSurvivePausesAndEveryCastIsSubmittedExactlyOnce() throws Exception {
        int n = 3000;
        var lag = new long[n];
        var sent = new AtomicLongArray(n);
        var writes = new AtomicLongArray(n);
        var schedule = new LoadDispatch(1000, START, SECONDS.toNanos(1), lag, sent, writes, failure,
                stopped::get, clock::get, clock::addAndGet);
        assertEquals(Thread.NORM_PRIORITY, schedule.writerPriority());
        var channel = new EmbeddedChannel();
        try {
            for (int i = 0; i < n; i++) {
                if (i == 300) clock.addAndGet(MILLISECONDS.toNanos(351));
                assertEquals(START + MILLISECONDS.toNanos(i), schedule.due(i));
                schedule.submit(i, channel, Unpooled.buffer(4).writeInt(i));
                assertEquals(i + 1, schedule.submitted());
                assertEquals(sent.get(i) - schedule.due(i), lag[i]);
                assertTrue(lag[i] >= 0);
                if (i >= LoadDispatch.BURST) {
                    assertTrue(sent.get(i) - sent.get(i - LoadDispatch.BURST) >= LoadDispatch.WINDOW);
                }
                assertTrue(writes.get(i) > 0);
                io.netty.buffer.ByteBuf frame = channel.readOutbound();
                try {
                    assertEquals(i, frame.readInt());
                } finally {
                    frame.release();
                }
            }
            assertTrue(lag[300] >= MILLISECONDS.toNanos(350));
            assertTrue(lag[500] > 0);
            assertEquals(0, lag[999]);
            assertEquals(0, lag[n - 1]);
            assertNull(channel.readOutbound());
            assertNull(failure.get());
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test void preservesFractionalSlotOffsetsAndReleasesTheNextFrameWhenCancelled() throws Exception {
        long period = SECONDS.toNanos(7);
        var schedule = new LoadDispatch(12, START, period, new long[24], new AtomicLongArray(24), null,
                failure, stopped::get, clock::get, nanos -> {
                    clock.addAndGet(nanos);
                    stopped.set(true);
                });
        assertEquals(START + period + period * 11 / 12, schedule.due(23));
        var channel = new EmbeddedChannel();
        try {
            clock.set(START - SECONDS.toNanos(1));
            var frame = Unpooled.buffer(2).writeShort(123);
            assertThrows(IOException.class, () -> schedule.submit(0, channel, frame));
            assertEquals(0, frame.refCnt());
            assertEquals(0, schedule.submitted());
            assertNull(channel.readOutbound());
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test void writeFailureStopsFutureSubmissionsWithoutReusingTheFrame() throws Exception {
        var schedule = new LoadDispatch(2, START, SECONDS.toNanos(1), new long[2], new AtomicLongArray(2),
                null, failure, stopped::get, clock::get, clock::addAndGet);
        var channel = new EmbeddedChannel(new io.netty.channel.ChannelOutboundHandlerAdapter() {
            @Override public void write(io.netty.channel.ChannelHandlerContext ctx, Object msg,
                                        io.netty.channel.ChannelPromise promise) {
                io.netty.util.ReferenceCountUtil.release(msg);
                promise.setFailure(new IOException("simulated write failure"));
            }
        });
        try {
            var first = Unpooled.buffer(2).writeShort(1);
            schedule.submit(0, channel, first);
            channel.runPendingTasks();
            assertNotNull(failure.get());
            assertEquals(0, first.refCnt());
            var next = Unpooled.buffer(2).writeShort(2);
            assertThrows(IOException.class, () -> schedule.submit(1, channel, next));
            assertEquals(0, next.refCnt());
            assertEquals(1, schedule.submitted());
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test void missingWriteCompletionsBoundPendingWorkAndStopWithoutSkipping() throws Exception {
        int limit = LoadDispatch.MAX_WRITES;
        var schedule = new LoadDispatch(1000, START, SECONDS.toNanos(1), new long[limit + 1],
                new AtomicLongArray(limit + 1), null, failure, stopped::get, clock::get, clock::addAndGet);
        var channel = mock(Channel.class);
        var pending = mock(ChannelFuture.class);
        when(channel.writeAndFlush(any())).thenAnswer(call -> {
            call.<io.netty.buffer.ByteBuf>getArgument(0).release();
            return pending;
        });
        for (int i = 0; i < limit; i++) schedule.submit(i, channel, Unpooled.buffer(4).writeInt(i));
        var next = Unpooled.buffer(4).writeInt(limit);
        assertThrows(IOException.class, () -> schedule.submit(limit, channel, next));
        assertEquals(0, next.refCnt());
        assertEquals(limit, schedule.submitted());
        verify(channel, times(limit)).writeAndFlush(any());
    }

    @Test void progressIncludesAllSubmittedLagsAndPairsPlanWithTheSameReplySamples() {
        long ms = MILLISECONDS.toNanos(1);
        long[] lag = {999 * ms, 10 * ms, 100 * ms, 9 * ms, 800 * ms};
        var replies = new AtomicLongArray(new long[]{1500 * ms, 50 * ms, 0, 100 * ms, 1600 * ms});
        String report = EncryptedLoadClient.recentMetrics(lag, replies, 1, 4);
        assertTrue(report.contains("recentSendLagSamples=3 "));
        assertTrue(report.contains("recentSendLagP99ms=100.000 "));
        assertTrue(report.contains("recentHpReplySamples=2 "));
        assertTrue(report.contains("recentHpReplyP99ms=100.000 "));
        assertTrue(report.contains("recentPlannedReplySamples=2 "));
        assertTrue(report.contains("recentPlannedReplyP99ms=109.000 "));
        assertTrue(report.contains("recentPending=1"));
        replies.set(2, 60 * ms);
        assertTrue(EncryptedLoadClient.recentMetrics(lag, replies, 1, 4)
                .contains("recentPlannedReplyP99ms=160.000 "));
        assertEquals(100 * ms, lag[2]);
    }
}
