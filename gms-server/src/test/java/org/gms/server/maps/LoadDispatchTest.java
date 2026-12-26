package org.gms.server.maps;

import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.embedded.EmbeddedChannel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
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

    @Test void onlyExplicitOneMillisecondSlotsUsePreciseDispatch() {
        assertTrue(LoadDispatch.usePreciseClock(true, 1000, SECONDS.toNanos(1)));
        assertFalse(LoadDispatch.usePreciseClock(false, 1000, SECONDS.toNanos(1)));
        assertFalse(LoadDispatch.usePreciseClock(true, 8, SECONDS.toNanos(1)));
        assertFalse(LoadDispatch.usePreciseClock(true, 1000, SECONDS.toNanos(2)));
    }

    @Test void preciseRecoverySpacesWritesWithoutReenteringCoarseTimerOrShiftingDeadlines() throws Exception {
        int count = 1400;
        var lag = new long[count];
        var sent = new AtomicLongArray(count);
        var schedule = new LoadDispatch(1000, START, SECONDS.toNanos(1), lag, sent, null, failure,
                stopped::get, () -> clock.getAndAdd(10_000), nanos -> fail("Unexpected park: " + nanos), true);
        var channel = new EmbeddedChannel();
        try {
            for (int i = 0; i < count; i++) {
                if (i == 64) clock.addAndGet(MILLISECONDS.toNanos(350));
                schedule.submit(i, channel, Unpooled.buffer(4).writeInt(i));
                assertEquals(START + MILLISECONDS.toNanos(i), schedule.due(i));
                assertEquals(sent.get(i) - schedule.due(i), lag[i]);
                if (i > 0) assertTrue(sent.get(i) - sent.get(i - 1) >= LoadDispatch.PRECISE_GAP);
                if (i >= LoadDispatch.BURST) {
                    assertTrue(sent.get(i) - sent.get(i - LoadDispatch.BURST) >= LoadDispatch.WINDOW);
                }
            }
            assertTrue(lag[64] >= MILLISECONDS.toNanos(349));
            assertTrue(lag[620] >= MILLISECONDS.toNanos(70));
            assertTrue(lag[1000] < MILLISECONDS.toNanos(1));
            assertEquals(count, schedule.submitted());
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
