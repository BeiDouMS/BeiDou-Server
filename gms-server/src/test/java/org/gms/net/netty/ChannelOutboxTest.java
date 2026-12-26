package org.gms.net.netty;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import org.gms.net.packet.Packet;
import org.junit.jupiter.api.Test;

import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ChannelOutboxTest {
    private static final class BusyWindow {
        final java.util.ArrayDeque<Runnable> tasks = new java.util.ArrayDeque<>();
        final io.netty.channel.EventLoop loop = mock(io.netty.channel.EventLoop.class);
        final ChannelOutbox.Window batch = new ChannelOutbox.Window(loop);
        final java.util.List<ChannelOutbox> boxes = new java.util.ArrayList<>();
        final io.netty.channel.Channel transport = mock(io.netty.channel.Channel.class);

        BusyWindow() {
            doAnswer(call -> { tasks.addLast(call.getArgument(0)); return null; }).when(loop).execute(any(Runnable.class));
            doAnswer(call -> { tasks.addLast(call.getArgument(0)); return null; }).when(loop)
                    .schedule(any(Runnable.class), eq(0L), eq(TimeUnit.NANOSECONDS));
            when(transport.isActive()).thenReturn(true);
            when(transport.isWritable()).thenReturn(true);
            when(transport.eventLoop()).thenReturn(loop);
            when(transport.write(any())).thenReturn(mock(io.netty.channel.ChannelFuture.class));
            for (int i = 0; i <= ChannelOutbox.Window.MAX_SENDERS * 2; i++) {
                var box = new ChannelOutbox(transport);
                boxes.add(box);
                assertTrue(box.offer(() -> new byte[]{1, 2}));
                // 用同一个广播窗口接管每条连接首次提交的发送任务。
                tasks.removeFirst();
                batch.add(box);
            }
        }

        void run() {
            batch.run();
            while (!tasks.isEmpty()) tasks.removeFirst().run();
        }
    }

    @Test void crowdedWindowYieldsToOtherTasksAndSkipsClosedSenders() {
        var window = new BusyWindow();
        var last = window.boxes.getLast();
        window.tasks.add(() -> {
            long written = window.boxes.stream().mapToLong(box -> box.stats().written()).sum();
            assertTrue(written > 0 && written <= ChannelOutbox.Window.MAX_SENDERS);
            last.channelInactive(mock(ChannelHandlerContext.class));
        });
        window.run();
        for (var box : window.boxes) {
            assertEquals(box == last ? 0 : 1, box.stats().written());
            assertEquals(0, box.stats().queued());
        }
        verify(window.transport, times(window.boxes.size() - 1)).flush();
    }

    @Test void rejectingContinuationClosesOnlyTheRemainingSenders() {
        var window = new BusyWindow();
        doThrow(new java.util.concurrent.RejectedExecutionException()).when(window.loop)
                .schedule(any(Runnable.class), eq(0L), eq(TimeUnit.NANOSECONDS));
        window.run();
        int closed = 0;
        for (var box : window.boxes) {
            assertEquals(0, box.stats().queued());
            assertEquals(0, box.stats().bytes());
            if (box.stats().written() == 0) {
                closed++;
                assertFalse(box.offer(() -> new byte[2]));
            }
        }
        assertTrue(closed > 0 && closed < window.boxes.size());
        verify(window.transport, times(closed)).close();
    }

    @Test void multipleReadySendersShareOneContinuationAndRetainFifo() {
        var window = new BusyWindow();
        window.run();
        var senders = window.boxes;
        for (var sender : senders) {
            assertTrue(sender.offer(() -> new byte[]{42}));
            window.tasks.removeLast();
            window.batch.resumeLater(sender);
        }
        assertEquals(1, window.tasks.size());
        window.tasks.removeFirst().run();
        assertTrue(senders.getFirst().stats().written() == 2 && senders.getLast().stats().written() == 1);
        assertEquals(1, window.tasks.size());
        while (!window.tasks.isEmpty()) window.tasks.removeFirst().run();
        for (var sender : senders) assertEquals(2, sender.stats().written());
    }

    @Test void expiringWindowJoinsPendingContinuationWithoutReordering() {
        var window = new BusyWindow();
        window.batch.run();
        assertEquals(1, window.tasks.size());
        var last = new ChannelOutbox(window.transport);
        assertTrue(last.offer(() -> new byte[]{7}));
        window.tasks.removeLast();
        window.batch.add(last);
        window.batch.run();
        assertEquals(1, window.tasks.size());
        assertEquals(0, last.stats().written());
        while (!window.tasks.isEmpty()) window.tasks.removeFirst().run();
        assertEquals(1, last.stats().written());
        assertTrue(window.boxes.stream().allMatch(box -> box.stats().written() == 1));
    }

    @Test void firstBroadcastSharesOneImmediateTaskAndYieldsBeforeTheLastRecipient() {
        var window = new BusyWindow();
        window.run();
        var ctx = mock(ChannelHandlerContext.class);
        when(ctx.channel()).thenReturn(window.transport);
        when(ctx.pipeline()).thenReturn(mock(ChannelPipeline.class));
        try {
            var frame = ChannelOutbox.Frame.of(() -> new byte[]{42});
            for (var sender : window.boxes) {
                sender.handlerAdded(ctx);
                assertTrue(sender.offer(frame));
            }
            assertEquals(1, window.tasks.size());
            window.tasks.removeFirst().run();
            long sent = window.boxes.stream().mapToLong(box -> box.stats().written() - 1).sum();
            assertTrue(sent > 0 && sent <= ChannelOutbox.Window.MAX_SENDERS);
            assertEquals(1, window.tasks.size());
            while (!window.tasks.isEmpty()) window.tasks.removeFirst().run();
            for (var sender : window.boxes) assertEquals(2, sender.stats().written());
        } finally {
            for (var sender : window.boxes) sender.handlerRemoved(ctx);
        }
    }

    @Test void expiredSendersDoNotReenterTheSharedWindowWhileWaitingForTheirTurn() {
        var window = new BusyWindow();
        window.run();
        var ctx = mock(ChannelHandlerContext.class);
        when(ctx.channel()).thenReturn(window.transport);
        when(ctx.pipeline()).thenReturn(mock(ChannelPipeline.class));
        doAnswer(call -> { window.tasks.addLast(call.getArgument(0)); return null; })
                .when(window.loop).schedule(any(Runnable.class), anyLong(), eq(TimeUnit.MILLISECONDS));
        var senders = new java.util.ArrayList<ChannelOutbox>();
        try {
            var frame = ChannelOutbox.Frame.of(() -> new byte[]{1});
            for (int i = 0; i <= ChannelOutbox.Window.MAX_SENDERS; i++) {
                var sender = new ChannelOutbox(window.transport, () -> 1L);
                sender.handlerAdded(ctx);
                senders.add(sender);
                assertTrue(sender.offer(frame));
            }
            while (!window.tasks.isEmpty()) window.tasks.removeFirst().run();
            for (var sender : senders) assertTrue(sender.offer(frame));
            var timer = assertInstanceOf(ChannelOutbox.Window.class, window.tasks.removeFirst());
            var last = senders.getLast();
            timer.promote(last); // 早先的提速请求迟到，不能把下一批的末端连接抢到前面
            assertTrue(window.tasks.isEmpty());
            timer.run();
            assertEquals(1, last.stats().written());
            synchronized (timer) {
                // 当前已就绪，即使新窗口正在登记其他连接，个人回包仍能直接入队。
                assertTimeoutPreemptively(java.time.Duration.ofSeconds(3),
                        () -> { assertTrue(last.offer(() -> new byte[]{2})); });
            }
            assertEquals(1, window.tasks.size());
            while (!window.tasks.isEmpty()) window.tasks.removeFirst().run();
            assertEquals(3, last.stats().written());
            assertEquals(0, last.stats().queued());
        } finally {
            for (var sender : senders) sender.handlerRemoved(ctx);
        }
    }

    @Test void privateResponseWakesOnlyItsOwnFifoWithoutWaitingForTheBroadcastTimer() {
        var channel = new EmbeddedChannel();
        channel.freezeTime();
        var box = new ChannelOutbox(channel, () -> 1L);
        channel.pipeline().addLast(box);
        try {
            assertTrue(box.offer(ChannelOutbox.Frame.of(() -> new byte[]{0})));
            channel.runPendingTasks();
            assertEquals(1, box.stats().written());
            assertTrue(box.offer(ChannelOutbox.Frame.of(() -> new byte[]{1})));
            channel.runPendingTasks();
            assertEquals(1, box.stats().queued());
            assertTrue(box.offer(() -> new byte[]{2}));
            assertTrue(box.offer(ChannelOutbox.Frame.of(() -> new byte[]{3})));
            channel.runPendingTasks();
            assertEquals(4, box.stats().written());
            assertEquals(2, box.stats().flushes());

            // 原有窗口尚未到期。它只能接管新的队尾，不能重复投递已提前发出的连接。
            assertTrue(box.offer(ChannelOutbox.Frame.of(() -> new byte[]{4})));
            channel.runPendingTasks();
            assertEquals(1, box.stats().queued());
            channel.advanceTimeBy(7, TimeUnit.MILLISECONDS);
            channel.runPendingTasks();
            for (int i = 0; i < 5; i++) {
                Packet packet = channel.readOutbound();
                assertArrayEquals(new byte[]{(byte) i}, packet.getBytes());
            }
            assertNull(channel.readOutbound());
            assertEquals(5, box.stats().written());
            assertEquals(3, box.stats().flushes());
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test void eitherPressureThresholdWakesTheBatchBeforeTheTimer() {
        for (int count : new int[]{ChannelOutbox.EARLY_PACKETS, 2}) {
            var channel = new EmbeddedChannel();
            channel.freezeTime();
            var box = new ChannelOutbox(channel, () -> 1L);
            channel.pipeline().addLast(box);
            try {
                int size = count == 2 ? ChannelOutbox.EARLY_BYTES / 2 - 4 : 8;
                var frame = ChannelOutbox.Frame.of(() -> new byte[size]);
                assertTrue(box.offer(frame));
                channel.runPendingTasks();
                for (int i = 0; i < count - 1; i++) assertTrue(box.offer(frame));
                channel.runPendingTasks();
                assertEquals(count - 1, box.stats().queued());
                assertTrue(box.offer(frame));
                channel.runPendingTasks();
                assertEquals(0, box.stats().queued());
                assertEquals(count + 1, box.stats().written());
                assertEquals(2, box.stats().flushes());
                assertFalse(box.stats().overloaded());
            } finally {
                channel.finishAndReleaseAll();
            }
        }
    }

    @Test void rejectedEarlyWakeClearsItsQueueAndCannotBeRetriedByTheOldTimer() {
        var window = new BusyWindow();
        window.run();
        var ctx = mock(ChannelHandlerContext.class);
        when(ctx.channel()).thenReturn(window.transport);
        when(ctx.pipeline()).thenReturn(mock(ChannelPipeline.class));
        var box = new ChannelOutbox(window.transport, () -> 1L);
        box.handlerAdded(ctx);
        try {
            var frame = ChannelOutbox.Frame.of(() -> new byte[]{10});
            assertTrue(box.offer(frame));
            window.tasks.removeFirst().run();
            doAnswer(call -> { window.tasks.addLast(call.getArgument(0)); return null; })
                    .when(window.loop).schedule(any(Runnable.class), anyLong(), eq(TimeUnit.MILLISECONDS));
            assertTrue(box.offer(frame));
            doThrow(new RejectedExecutionException()).when(window.loop).execute(any(Runnable.class));
            assertFalse(box.offer(() -> new byte[]{11}));
            assertFalse(box.offer(frame));
            assertEquals(0, box.stats().queued());
            window.tasks.removeFirst().run();
            assertEquals(1, box.stats().written());
            assertTrue(window.tasks.isEmpty());
            verify(window.transport).close();
        } finally {
            box.handlerRemoved(ctx);
        }
    }

    @Test void activeSenderYieldsAndCompletesMultipleSlicesInOrder() {
        var channel = new EmbeddedChannel();
        var box = new ChannelOutbox(channel);
        channel.pipeline().addLast(box);
        try {
            for (int i = 0; i < 300; i++) {
                byte value = (byte) i;
                assertTrue(box.offer(() -> new byte[]{value}));
            }
            for (int cycle = 0; cycle < 4; cycle++) {
                channel.advanceTimeBy(1, TimeUnit.MILLISECONDS);
                channel.runPendingTasks();
                channel.runScheduledPendingTasks();
            }
            assertEquals(0, box.stats().queued());
            for (int i = 0; i < 300; i++) {
                Packet packet = channel.readOutbound();
                assertNotNull(packet);
                assertEquals((byte) i, packet.getBytes()[0]);
            }
            assertTrue(channel.isActive());
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test void senderBatchesAndProtectsBytesUntilNormalClose() {
        var channel = new EmbeddedChannel();
        var box = new ChannelOutbox(channel);
        channel.pipeline().addLast(box);
        try {
            byte[] source = new byte[2];
            for (int i = 0; i < 300; i++) {
                source[0] = (byte) i;
                assertTrue(box.offer(() -> source));
            }
            box.finish();
            assertFalse(box.offer(() -> source));
            channel.runPendingTasks();
            for (int i = 0; i < 300; i++) {
                Packet packet = channel.readOutbound();
                assertNotNull(packet);
                byte[] first = packet.getBytes();
                first[0]++;
                assertEquals((byte) i, packet.getBytes()[0]);
            }
            assertEquals(3, box.stats().flushes());
            assertFalse(channel.isActive());
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test void lostWritabilityDoesNotBlockOtherRecipientsAndWakesOnlyOnce() {
        var slow = new EmbeddedChannel();
        var fast = new EmbeddedChannel();
        var a = new ChannelOutbox(slow);
        var b = new ChannelOutbox(fast);
        slow.pipeline().addLast(a);
        fast.pipeline().addLast(b);
        try {
            slow.unsafe().outboundBuffer().setUserDefinedWritability(1, false);
            slow.runPendingTasks();
            for (int i = 0; i < 40; i++) {
                var packet = ChannelOutbox.Frame.of(() -> new byte[20]);
                a.offer(packet);
                b.offer(packet);
            }
            fast.runPendingTasks();
            slow.runPendingTasks();
            assertEquals(40, b.stats().written());
            assertEquals(40, a.stats().queued());
            assertEquals(0, a.stats().written());
            slow.unsafe().outboundBuffer().setUserDefinedWritability(1, true);
            slow.runPendingTasks();
            slow.advanceTimeBy(6, TimeUnit.SECONDS);
            slow.runScheduledPendingTasks();
            assertTrue(slow.isActive());
            assertEquals(40, a.stats().written());
            assertEquals(1, a.stats().flushes());
        } finally {
            slow.finishAndReleaseAll();
            fast.finishAndReleaseAll();
        }
    }

    @Test void closeCannotHangWhenTheLastFlushNeverCompletesBelowHighWatermark() {
        var channel = new EmbeddedChannel(new ChannelOutboundHandlerAdapter() {
            @Override public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) {
                if (msg instanceof Packet) ctx.write(msg, promise);
                else io.netty.util.ReferenceCountUtil.release(msg); // 故意让最后的回执悬挂
            }
        });
        var box = new ChannelOutbox(channel);
        channel.pipeline().addLast(box);
        try {
            assertTrue(box.offer(() -> new byte[2]));
            box.finish();
            channel.runPendingTasks();
            assertTrue(channel.isWritable() && channel.isActive());
            channel.advanceTimeBy(6, TimeUnit.SECONDS);
            channel.runScheduledPendingTasks();
            channel.runPendingTasks();
            assertFalse(channel.isActive());
            assertTrue(box.stats().overloaded());
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test void sustainedStallOrEitherHardLimitClosesOnlyThisSession() {
        for (int mode = 0; mode < 3; mode++) {
            var channel = new EmbeddedChannel();
            var box = new ChannelOutbox(channel);
            channel.pipeline().addLast(box);
            try {
                channel.unsafe().outboundBuffer().setUserDefinedWritability(1, false);
                channel.runPendingTasks();
                int size = mode == 1 ? 32764 : 4;
                var frame = ChannelOutbox.Frame.of(() -> new byte[size]);
                if (mode == 0) {
                    box.offer(frame);
                    channel.advanceTimeBy(6, TimeUnit.SECONDS);
                    channel.runScheduledPendingTasks();
                } else {
                    int max = mode == 1 ? ChannelOutbox.MAX_BYTES / 32768 : ChannelOutbox.MAX_PACKETS;
                    for (int n = 0; n < max; n++) assertTrue(box.offer(frame));
                    assertFalse(box.offer(frame));
                }
                channel.runPendingTasks();
                assertFalse(channel.isActive());
                assertTrue(box.stats().overloaded());
                assertEquals(0, box.stats().queued());
                assertEquals(0, box.stats().bytes());
                assertTrue(box.stats().peakBytes() <= ChannelOutbox.MAX_BYTES);
            } finally {
                channel.finishAndReleaseAll();
            }
        }
    }
}
