package org.gms.net.netty;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import org.gms.net.encryption.PacketCodec;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.OutPacket;
import org.gms.net.packet.Packet;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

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

    /** 分开记录立即唤醒、零延时续写和合并定时器，不依赖线程调度和墙钟。 */
    private static final class WindowProbe implements AutoCloseable {
        final io.netty.channel.EventLoop loop = mock(io.netty.channel.EventLoop.class);
        final io.netty.channel.Channel channel = mock(io.netty.channel.Channel.class);
        final ChannelHandlerContext context = mock(ChannelHandlerContext.class);
        final java.util.ArrayDeque<Runnable> tasks = new java.util.ArrayDeque<>();
        final java.util.ArrayDeque<Runnable> timers = new java.util.ArrayDeque<>();
        final java.util.List<Integer> writes = new java.util.ArrayList<>();
        final java.util.List<ChannelOutbox> boxes = new java.util.ArrayList<>();
        java.util.function.IntConsumer onWrite = ignored -> {};
        Runnable onClock = () -> {};
        int wakes;
        boolean rejectContinuation;
        final AtomicLong now = new AtomicLong(1);

        WindowProbe() {
            doAnswer(call -> {
                wakes++;
                tasks.addLast(call.getArgument(0));
                return null;
            }).when(loop).execute(any(Runnable.class));
            doAnswer(call -> {
                if (rejectContinuation) throw new RejectedExecutionException();
                tasks.addLast(call.getArgument(0));
                return null;
            }).when(loop).schedule(any(Runnable.class), eq(0L), eq(TimeUnit.NANOSECONDS));
            doAnswer(call -> {
                timers.addLast(call.getArgument(0));
                return null;
            }).when(loop).schedule(any(Runnable.class), anyLong(), eq(TimeUnit.MILLISECONDS));
            when(channel.isActive()).thenReturn(true);
            when(channel.isWritable()).thenReturn(true);
            when(channel.eventLoop()).thenReturn(loop);
            when(context.channel()).thenReturn(channel);
            when(context.pipeline()).thenReturn(mock(ChannelPipeline.class));
            var future = mock(io.netty.channel.ChannelFuture.class);
            doAnswer(call -> {
                int value = call.<Packet>getArgument(0).getBytes()[0] & 255;
                writes.add(value);
                onWrite.accept(value);
                return future;
            }).when(channel).write(any());
        }

        ChannelOutbox connect() {
            var box = new ChannelOutbox(channel, () -> {
                onClock.run();
                return now.get();
            });
            box.handlerAdded(context);
            boxes.add(box);
            return box;
        }

        void pump() {
            int remaining = 256;
            while (!tasks.isEmpty()) {
                assertTrue(--remaining >= 0, "Window did not reach idle");
                tasks.removeFirst().run();
            }
        }

        @Override public void close() {
            for (var box : boxes) box.handlerRemoved(context);
        }
    }

    private static ChannelOutbox.Frame frame(int value) {
        return ChannelOutbox.Frame.of(() -> new byte[]{(byte) value});
    }

    private static Packet spawn(int id) {
        var packet = OutPacket.create(SendOpcode.SPAWN_PLAYER);
        packet.writeInt(id);
        return packet;
    }

    @Test void spawnBurstKeepsIndividualFramesAndPrivateReplyPromotesTheWholeFifo() {
        try (var probe = new WindowProbe()) {
            var codec = mock(PacketCodec.class);
            when(probe.context.pipeline().get(PacketCodec.class)).thenReturn(codec);
            var future = mock(ChannelFuture.class);
            var written = new ArrayList<byte[]>();
            doAnswer(call -> {
                Object value = call.getArgument(0);
                if (value instanceof ChannelOutbox.Batch batch) {
                    for (int i = 0; i < batch.count(); i++) written.add(batch.packet(i).getBytes());
                } else written.add(((Packet) value).getBytes());
                return future;
            }).when(probe.channel).write(any());
            var box = probe.connect();
            assertTrue(box.offer(spawn(1)));
            probe.pump();
            assertEquals(1, written.size());
            assertTrue(box.offer(spawn(2)));
            assertTrue(box.offer(spawn(3)));
            probe.pump();
            assertEquals(1, written.size());
            assertEquals(1, probe.timers.size());
            var field = OutPacket.create(SendOpcode.SET_FIELD);
            assertTrue(box.offer(field));
            probe.pump();
            assertEquals(4, written.size());
            for (int id = 1; id <= 3; id++) assertArrayEquals(spawn(id).getBytes(), written.get(id - 1));
            assertArrayEquals(field.getBytes(), written.getLast());
            probe.timers.removeFirst().run();
            probe.pump();
            assertEquals(2, box.stats().flushes());
            assertEquals(0, box.stats().queued());
            probe.now.addAndGet(TimeUnit.MILLISECONDS.toNanos(25));
            assertTrue(box.offer(spawn(4)));
            probe.pump();
            assertEquals(5, written.size());
        }
    }

    @Test void arrivingBroadcastsShareThePendingContinuationThenWakeAgainAfterIdle() {
        try (var probe = new WindowProbe()) {
            int quota = ChannelOutbox.Window.MAX_SENDERS;
            for (int i = 0; i <= quota; i++) assertTrue(probe.connect().offer(frame(i)));
            assertEquals(1, probe.wakes);
            probe.tasks.removeFirst().run();
            assertTrue(!probe.writes.isEmpty() && probe.writes.size() <= quota);
            for (int i = quota + 1; i <= 2 * quota; i++) assertTrue(probe.connect().offer(frame(i)));
            assertEquals(1, probe.tasks.size());
            assertEquals(1, probe.wakes, "No extra wake task while a continuation owns the queue");
            probe.pump();
            assertEquals(java.util.stream.IntStream.rangeClosed(0, 2 * quota).boxed().toList(), probe.writes);
            assertTrue(probe.connect().offer(frame(77)));
            assertEquals(2, probe.wakes);
            probe.pump();
            assertEquals(77, probe.writes.getLast());
            assertTrue(probe.boxes.stream().allMatch(box -> box.stats().written() == 1 && box.stats().queued() == 0));
        }
    }

    @Test void pendingFirstBroadcastCannotSkipTheNetworkTurnForAnExhaustedPrivateSender() {
        try (var probe = new WindowProbe()) {
            var privateSender = probe.connect();
            for (int i = 0; i <= ChannelOutbox.SLICE; i++) assertTrue(privateSender.offer(() -> new byte[]{1}));
            var broadcast = probe.connect();
            assertTrue(broadcast.offer(frame(2)));
            assertEquals(2, probe.tasks.size());
            probe.tasks.removeFirst().run();
            assertEquals(ChannelOutbox.SLICE, privateSender.stats().written());
            assertEquals(2, probe.tasks.size());
            probe.tasks.removeFirst().run();
            assertEquals(ChannelOutbox.SLICE, privateSender.stats().written());
            assertEquals(1, probe.tasks.size());
            probe.pump();
            assertEquals(ChannelOutbox.SLICE + 1, privateSender.stats().written());
            assertEquals(1, broadcast.stats().written());
        }
    }

    @Test void lastWriteHandsOffConcurrentArrivalsEvenWhenReschedulingIsRejected() {
        for (boolean reject : new boolean[]{false, true}) {
            try (var probe = new WindowProbe()) {
                var first = probe.connect();
                var next = probe.connect();
                probe.rejectContinuation = reject;
                probe.onWrite = value -> {
                    if (value != 1) return;
                    assertTrue(next.offer(frame(2)));
                    assertTrue(next.offer(() -> new byte[]{3}));
                    assertTrue(probe.tasks.isEmpty());
                };
                assertTrue(first.offer(frame(1)));
                probe.pump();
                assertEquals(1, probe.wakes);
                assertEquals(1, first.stats().written());
                assertEquals(0, next.stats().queued());
                assertEquals(0, next.stats().bytes());
                if (reject) {
                    assertEquals(java.util.List.of(1), probe.writes);
                    assertFalse(next.offer(frame(4)));
                    verify(probe.channel).close();
                } else {
                    assertEquals(java.util.List.of(1, 2, 3), probe.writes);
                    verify(probe.channel, never()).close();
                }
            }
        }
    }

    @Test void onlyRecentDenseExpirationsExtendTheNextBroadcastWindow() {
        try (var probe = new WindowProbe()) {
            var clock = new AtomicLong(1);
            var batch = new ChannelOutbox.Window(probe.loop, clock::get);
            for (int n = 0; n < ChannelOutbox.Window.DENSE_SENDERS; n++) {
                batch.add(probe.connect());
            }
            verify(probe.loop).schedule(any(Runnable.class), eq(6L), eq(TimeUnit.MILLISECONDS));
            probe.timers.removeFirst().run();
            probe.pump();
            batch.add(probe.boxes.getFirst());
            verify(probe.loop).schedule(any(Runnable.class), eq(14L), eq(TimeUnit.MILLISECONDS));
            probe.timers.removeFirst().run();
            probe.pump();
            for (var sender : probe.boxes) batch.add(sender);
            verify(probe.loop, times(2)).schedule(any(Runnable.class), eq(6L), eq(TimeUnit.MILLISECONDS));
            probe.timers.removeFirst().run();
            probe.pump();
            clock.addAndGet(TimeUnit.MILLISECONDS.toNanos(61));
            batch.add(probe.boxes.getFirst());
            verify(probe.loop, times(3)).schedule(any(Runnable.class), eq(6L), eq(TimeUnit.MILLISECONDS));
            probe.timers.removeFirst().run();
            probe.pump();
        }
    }

    @Test void lateDenseExpiryRecoversAtSixMillisecondsAndReportsRealQueueWait() {
        try (var probe = new WindowProbe()) {
            int count = ChannelOutbox.Window.DENSE_SENDERS;
            for (int n = 0; n < count; n++) assertTrue(probe.connect().offer(frame(n)));
            probe.pump();
            for (var sender : probe.boxes) assertTrue(sender.offer(frame(1)));
            var window = assertInstanceOf(ChannelOutbox.Window.class, probe.timers.getFirst());
            // 6ms 窗口迟到 6ms，下一窗仍有 64 个发送者也先用短窗。
            probe.now.addAndGet(TimeUnit.MILLISECONDS.toNanos(12));
            probe.timers.removeFirst().run();
            probe.pump();
            for (var sender : probe.boxes) assertTrue(sender.offer(frame(2)));
            verify(probe.loop, times(2)).schedule(any(Runnable.class), eq(6L), eq(TimeUnit.MILLISECONDS));
            probe.now.addAndGet(TimeUnit.MILLISECONDS.toNanos(6));
            probe.timers.removeFirst().run();
            probe.pump();
            for (var sender : probe.boxes) assertTrue(sender.offer(frame(3)));
            verify(probe.loop).schedule(any(Runnable.class), eq(14L), eq(TimeUnit.MILLISECONDS));
            assertTrue(probe.boxes.getFirst().offer(() -> new byte[]{4}));
            probe.pump();
            probe.now.addAndGet(TimeUnit.MILLISECONDS.toNanos(14));
            probe.timers.removeFirst().run();
            probe.pump();
            var stats = window.snapshot();
            assertEquals(3, stats.windows());
            assertEquals(1, stats.denseWindows());
            assertEquals(1, stats.lateWindows());
            assertEquals(TimeUnit.MILLISECONDS.toNanos(6), stats.maxLateNanos());
            assertEquals(TimeUnit.MILLISECONDS.toNanos(14), stats.maxWaitNanos());
            assertEquals(3L * count - 1, stats.expiredSenders());
            assertEquals(count, stats.maxReady());
            assertEquals(count, stats.maxBatch());
            assertTrue(ChannelOutbox.windowStats().expiredSenders() >= stats.expiredSenders());
        }
    }

    @Test void denseExpiryRotatesOneTurnAtATimeWithoutSplittingOrReorderingConnections() {
        try (var probe = new WindowProbe()) {
            int count = ChannelOutbox.Window.DENSE_SENDERS;
            int turn = ChannelOutbox.Window.MAX_SENDERS;
            for (int i = 0; i < count; i++) assertTrue(probe.connect().offer(frame(i)));
            probe.pump();
            for (int round = 0; round <= count / turn; round++) {
                probe.writes.clear();
                for (int i = 0; i < count; i++) {
                    var sender = probe.boxes.get(i);
                    assertTrue(sender.offer(frame(i)));
                    assertTrue(sender.offer(frame(i + count)));
                }
                assertEquals(1, probe.timers.size());
                probe.now.addAndGet(TimeUnit.MILLISECONDS.toNanos(round == 0 ? 6 : 14));
                probe.timers.removeFirst().run();
                assertEquals(turn * 2, probe.writes.size());
                probe.pump();
                assertEquals(count * 2, probe.writes.size());
                for (int i = 0; i < count; i++) {
                    int id = (round * turn + i) % count;
                    assertEquals(id, probe.writes.get(i * 2));
                    assertEquals(id + count, probe.writes.get(i * 2 + 1));
                    var stats = probe.boxes.get(id).stats();
                    assertEquals(round + 2, stats.flushes());
                    assertEquals(0, stats.queued());
                }
            }
        }
    }

    @Test void denseWindowOnlyBorrowsMergeTimeWhileLateOrRecoveringFromASlowTurn() {
        try (var probe = new WindowProbe()) {
            int count = ChannelOutbox.Window.DENSE_SENDERS;
            for (int i = 0; i < count; i++) assertTrue(probe.connect().offer(frame(i)));
            probe.pump();
            for (var sender : probe.boxes) assertTrue(sender.offer(frame(1)));
            // 第一轮定时器迟到 2ms。仅下一轮回收 3ms，准点之后恢复 14ms。
            probe.now.addAndGet(TimeUnit.MILLISECONDS.toNanos(8));
            probe.timers.removeFirst().run();
            probe.pump();
            for (var sender : probe.boxes) assertTrue(sender.offer(frame(2)));
            verify(probe.loop).schedule(any(Runnable.class), eq(11L), eq(TimeUnit.MILLISECONDS));
            probe.now.addAndGet(TimeUnit.MILLISECONDS.toNanos(11));
            probe.timers.removeFirst().run();
            probe.pump();
            for (var sender : probe.boxes) assertTrue(sender.offer(frame(3)));
            verify(probe.loop).schedule(any(Runnable.class), eq(14L), eq(TimeUnit.MILLISECONDS));
            // 第三轮准点，但首片和续写之间停了 7ms。新连接仍可立即写出首包。
            probe.now.addAndGet(TimeUnit.MILLISECONDS.toNanos(14));
            var recent = probe.connect();
            assertTrue(recent.offer(frame(4)));
            probe.pump();
            probe.timers.removeFirst().run();
            assertFalse(probe.tasks.isEmpty());
            probe.now.addAndGet(TimeUnit.MILLISECONDS.toNanos(7));
            probe.pump();
            assertTrue(recent.offer(frame(5)));
            verify(probe.loop, times(2)).schedule(any(Runnable.class), eq(11L), eq(TimeUnit.MILLISECONDS));
            assertEquals(1, probe.timers.size());
            var window = assertInstanceOf(ChannelOutbox.Window.class, probe.timers.removeFirst());
            assertEquals(TimeUnit.MILLISECONDS.toNanos(21), window.snapshot().maxWaitNanos());
            assertEquals(1, window.snapshot().denseWindows());
            probe.now.addAndGet(TimeUnit.MILLISECONDS.toNanos(11));
            window.run();
            probe.pump();
            assertEquals(2, recent.stats().written());
        }
    }

    @Test void timerOvertakingAnImmediateWakeStillDrainsThePromotedFifoFirst() {
        try (var probe = new WindowProbe()) {
            for (int i = 0; i <= ChannelOutbox.Window.DENSE_SENDERS; i++) {
                assertTrue(probe.connect().offer(frame(i)));
            }
            probe.pump();
            probe.writes.clear();
            for (var sender : probe.boxes) assertTrue(sender.offer(frame(1)));
            var promoted = probe.boxes.getLast();
            assertTrue(promoted.offer(() -> new byte[]{2}));
            assertEquals(1, probe.tasks.size());
            probe.timers.removeFirst().run();
            assertEquals(1, probe.writes.get(0));
            assertEquals(2, probe.writes.get(1));
            assertEquals(2, promoted.stats().flushes());
            probe.pump();
            assertEquals(probe.boxes.size() + 1, probe.writes.size());
            assertTrue(probe.boxes.stream().allMatch(box -> box.stats().queued() == 0 && box.stats().flushes() == 2));
        }
    }

    @Test void promotionAndDetachDuringExpiryCannotBreakTheDetachedChainOrLoseTheNextWake() {
        try (var probe = new WindowProbe()) {
            for (int i = 0; i < 6; i++) assertTrue(probe.connect().offer(frame(0)));
            probe.pump();
            probe.writes.clear();
            for (int i = 0; i < 5; i++) assertTrue(probe.boxes.get(i).offer(frame(i + 1)));
            var removed = probe.boxes.get(1);
            var promoted = probe.boxes.get(3);
            var next = probe.boxes.get(5);
            var timer = assertInstanceOf(ChannelOutbox.Window.class, probe.timers.removeFirst());
            // 借用到期计时点精确复现：刚摘下旧链，尚未逐个发布 ready。
            probe.onClock = () -> {
                probe.onClock = () -> {};
                assertTrue(Thread.holdsLock(timer));
                removed.handlerRemoved(probe.context);
                assertTrue(promoted.offer(() -> new byte[]{44}));
            };
            probe.onWrite = id -> {
                if (id != 1) return;
                assertFalse(Thread.holdsLock(timer));
                assertTrue(next.offer(frame(6)));
                assertTrue(next.offer(() -> new byte[]{66}));
            };
            timer.run();
            probe.pump();
            assertEquals(List.of(1, 3, 4, 44, 5, 6, 66), probe.writes);
            assertFalse(removed.offer(frame(99)));
            assertEquals(0, removed.stats().queued());
            assertEquals(0, removed.stats().bytes());
            assertEquals(5, timer.snapshot().expiredSenders());
            assertEquals(1, probe.timers.size());
            probe.timers.removeFirst().run();
            probe.pump();
            assertEquals(7, probe.writes.size());
            assertTrue(promoted.offer(frame(7)));
            probe.timers.removeFirst().run();
            probe.pump();
            assertEquals(7, probe.writes.getLast());
            assertEquals(8, probe.writes.size());
        }
    }

    @Test void exactByteBudgetTransfersOneIndependentBatchAndDefersArrivalsDuringWrite() {
        try (var probe = new WindowProbe()) {
            when(probe.context.pipeline().get(PacketCodec.class)).thenReturn(mock(PacketCodec.class));
            var sender = probe.connect();
            var writes = new ArrayList<ChannelOutbox.Batch>();
            var future = mock(ChannelFuture.class);
            doAnswer(call -> {
                assertFalse(Thread.holdsLock(sender));
                writes.add(assertInstanceOf(ChannelOutbox.Batch.class, call.getArgument(0)));
                if (writes.size() == 1) {
                    assertTrue(sender.offer(() -> new byte[]{4}));
                    assertTrue(sender.offer(frame(5)));
                }
                return future;
            }).when(probe.channel).write(any());
            assertTrue(sender.offer(frame(1)));
            assertTrue(sender.offer(() -> new byte[]{2}));
            byte[] tail = new byte[64 * 1024 - 14];
            tail[0] = 3;
            assertTrue(sender.offer(ChannelOutbox.Frame.of(() -> tail)));
            probe.tasks.removeFirst().run();
            assertEquals(1, writes.size());
            assertEquals(64 * 1024, writes.getFirst().bytes());
            assertEquals(3, writes.getFirst().count());
            assertEquals(2, sender.stats().queued());
            assertEquals(10, sender.stats().bytes());
            probe.pump();
            assertEquals(2, writes.size());
            assertEquals(10, writes.getLast().bytes());
            assertEquals(2, writes.getLast().count());
            int expected = 1;
            for (var batch : writes) {
                for (int i = 0; i < batch.count(); i++) {
                    assertEquals(expected++, batch.packet(i).getBytes()[0]);
                }
            }
            assertEquals(5, sender.stats().written());
            assertEquals(2, sender.stats().flushes());
            assertEquals(0, sender.stats().bytes());
        }
    }

    @Test void codecPartialBatchAndBulkRemainderBothRespectWireHeadersAndOrder() {
        try (var probe = new WindowProbe()) {
            when(probe.context.pipeline().get(PacketCodec.class)).thenReturn(mock(PacketCodec.class));
            var sender = probe.connect();
            var writes = new ArrayList<ChannelOutbox.Batch>();
            var future = mock(ChannelFuture.class);
            doAnswer(call -> {
                writes.add(assertInstanceOf(ChannelOutbox.Batch.class, call.getArgument(0)));
                return future;
            }).when(probe.channel).write(any());
            for (int n = 0; n < 160; n++) {
                byte[] data = new byte[800];
                data[0] = (byte) n;
                assertTrue(sender.offer(ChannelOutbox.Frame.of(() -> data)));
            }
            probe.pump();
            assertEquals(2, writes.size());
            assertEquals(81, writes.getFirst().count());
            assertEquals(79, writes.getLast().count());
            int expected = 0;
            for (var batch : writes) {
                assertEquals(batch.count() * 804, batch.bytes());
                assertTrue(batch.bytes() <= 64 * 1024);
                for (int i = 0; i < batch.count(); i++) {
                    assertEquals(expected++, batch.packet(i).getBytes()[0] & 255);
                }
            }
            assertEquals(160, sender.stats().written());
            assertEquals(2, sender.stats().flushes());
            assertEquals(0, sender.stats().queued());
        }
    }

    @Test void severeCodecBacklogCombinesTwoSlicesThenYieldsAndReturnsToNormalFifo() {
        try (var probe = new WindowProbe()) {
            when(probe.context.pipeline().get(PacketCodec.class)).thenReturn(mock(PacketCodec.class));
            var sender = probe.connect();
            var peer = probe.connect();
            var batches = new ArrayList<ChannelOutbox.Batch>();
            var future = mock(ChannelFuture.class);
            doAnswer(call -> {
                batches.add(assertInstanceOf(ChannelOutbox.Batch.class, call.getArgument(0)));
                return future;
            }).when(probe.channel).write(any());
            for (int i = 0; i < 1024; i++) {
                byte[] bytes = {(byte) (i >>> 8), (byte) i};
                Packet packet = () -> bytes;
                assertTrue(sender.offer(i == 128 ? packet : ChannelOutbox.Frame.of(packet)));
            }
            assertTrue(peer.offer(frame(1)));
            assertTrue(peer.offer(frame(2)));
            probe.tasks.removeFirst().run();
            assertEquals(2, batches.size());
            assertEquals(256, batches.getFirst().count());
            assertEquals(2, batches.getLast().count());
            assertEquals(768, sender.stats().queued());
            assertEquals(0, peer.stats().queued());
            assertEquals(1, probe.tasks.size());
            probe.pump();
            int expected = 0;
            for (int i = 0; i < batches.size(); i++) {
                if (i == 1) continue;
                var batch = batches.get(i);
                assertEquals(i == 0 ? 256 : 128, batch.count());
                assertEquals(batch.count() * 6, batch.bytes());
                for (int j = 0; j < batch.count(); j++) {
                    var bytes = batch.packet(j).getBytes();
                    assertEquals(expected++, (bytes[0] & 255) * 256 + (bytes[1] & 255));
                }
            }
            assertEquals(1024, expected);
            var stats = sender.stats();
            assertEquals(1024, stats.peakPackets());
            assertEquals(1024, stats.written());
            assertEquals(7, stats.flushes());
            assertEquals(0, stats.queued());
            assertEquals(0, stats.bytes());
            assertFalse(stats.overloaded());
        }
    }

    @Test void codecBacklogKeepsTheByteLimitAndDoesNotChangeOtherSendersOrShutdown() {
        record Case(int count, int payload, boolean codec, boolean closing, int first) {}
        for (var test : List.of(new Case(1023, 8, true, false, 128),
                new Case(1024, 8, false, false, 128),
                new Case(1024, 8, true, true, 128),
                new Case(1024, 800, true, false, 81))) {
            try (var probe = new WindowProbe()) {
                if (test.codec()) {
                    when(probe.context.pipeline().get(PacketCodec.class)).thenReturn(mock(PacketCodec.class));
                    var future = mock(ChannelFuture.class);
                    when(probe.channel.writeAndFlush(any())).thenReturn(future);
                    doAnswer(call -> {
                        var batch = assertInstanceOf(ChannelOutbox.Batch.class, call.getArgument(0));
                        assertEquals(batch.count() * (test.payload() + 4), batch.bytes());
                        assertTrue(batch.bytes() <= 64 * 1024);
                        return future;
                    }).when(probe.channel).write(any());
                }
                var sender = probe.connect();
                var packet = ChannelOutbox.Frame.of(() -> new byte[test.payload()]);
                for (int n = 0; n < test.count(); n++) assertTrue(sender.offer(packet));
                if (test.closing()) sender.finish();
                probe.tasks.removeFirst().run();
                assertEquals(test.first(), sender.stats().written());
                assertEquals(test.count() - test.first(), sender.stats().queued());
                probe.pump();
                assertEquals(test.count(), sender.stats().written());
                assertEquals(0, sender.stats().bytes());
            }
        }
    }

    @Test void crowdedRecoveryLetsPeersRunWithoutAddingFlushesOrCuttingPrivateReplies() {
        for (boolean personal : new boolean[]{false, true}) {
            try (var probe = new WindowProbe()) {
                var first = probe.connect();
                int frames = ChannelOutbox.SLICE * 2 + 1;
                for (int i = 0; i < frames; i++) assertTrue(first.offer(frame(i)));
                if (personal) assertTrue(first.offer(() -> new byte[]{42}));
                for (int n = 1; n < ChannelOutbox.Window.MAX_SENDERS; n++) {
                    assertTrue(probe.connect().offer(frame(255)));
                }
                probe.tasks.removeFirst().run();
                int firstSlice = personal ? ChannelOutbox.SLICE : ChannelOutbox.SLICE / 2;
                assertEquals(firstSlice, first.stats().written());
                assertEquals(255, probe.writes.get(firstSlice));
                probe.pump();
                assertEquals(3, first.stats().flushes());
                assertEquals(0, first.stats().queued());
                int peers = ChannelOutbox.Window.MAX_SENDERS - 1;
                for (int i = 0; i < frames; i++) {
                    assertEquals(i & 255, probe.writes.get(i < firstSlice ? i : i + peers));
                }
                if (personal) assertEquals(42, probe.writes.getLast());
                assertTrue(first.offer(frame(7)));
                var window = assertInstanceOf(ChannelOutbox.Window.class, probe.timers.removeFirst());
                assertEquals(personal ? 0 : 1, window.snapshot().recoverySlices());
                window.run();
                probe.pump();
            }
        }
    }

    @Test void byteLimitedBacklogKeepsTwoFlushesEvenWhenTheWindowIsCrowded() {
        try (var probe = new WindowProbe()) {
            var first = probe.connect();
            var packet = ChannelOutbox.Frame.of(() -> new byte[800]);
            for (int i = 0; i < 160; i++) assertTrue(first.offer(packet));
            for (int n = 1; n < ChannelOutbox.Window.MAX_SENDERS; n++) {
                assertTrue(probe.connect().offer(frame(255)));
            }
            probe.tasks.removeFirst().run();
            int firstSlice = 64 * 1024 / (800 + 4);
            assertEquals(firstSlice, first.stats().written());
            assertEquals(160 - firstSlice, first.stats().queued());
            assertEquals(1, first.stats().flushes());
            probe.pump();
            assertEquals(160, first.stats().written());
            assertEquals(2, first.stats().flushes());
            assertEquals(0, first.stats().queued());
            assertEquals(0, first.stats().bytes());
        }
    }

    @Test void privateRepliesStillPromoteImmediatelyInDenseWindows() {
        try (var probe = new WindowProbe()) {
            for (int n = 0; n < ChannelOutbox.Window.DENSE_SENDERS; n++) assertTrue(probe.connect().offer(frame(n)));
            probe.pump();
            for (var sender : probe.boxes) assertTrue(sender.offer(frame(1)));
            probe.timers.removeFirst().run();
            probe.pump();
            for (var sender : probe.boxes) assertTrue(sender.offer(frame(2)));
            verify(probe.loop).schedule(any(Runnable.class), eq(14L), eq(TimeUnit.MILLISECONDS));
            var last = probe.boxes.getLast();
            assertTrue(last.offer(() -> new byte[]{3}));
            probe.pump();
            assertEquals(4, last.stats().written());
            assertEquals(1, probe.boxes.getFirst().stats().queued());
            probe.timers.removeFirst().run();
            probe.pump();
            assertTrue(probe.boxes.stream().allMatch(sender -> sender.stats().queued() == 0));
        }
    }

    @Test void delayedHeadMiddleTailCanBePromotedRemovedAndRequeuedWithoutReordering() {
        try (var probe = new WindowProbe()) {
            for (int i = 0; i < 6; i++) assertTrue(probe.connect().offer(frame(0)));
            probe.pump();
            probe.writes.clear();
            var boxes = probe.boxes;
            for (int i = 0; i < 6; i++) assertTrue(boxes.get(i).offer(frame(i)));
            assertEquals(1, probe.timers.size());
            assertTrue(probe.tasks.isEmpty());
            var timer = assertInstanceOf(ChannelOutbox.Window.class, probe.timers.getFirst());
            probe.onWrite = value -> assertFalse(Thread.holdsLock(timer));
            for (int n : new int[]{0, 3, 5}) assertTrue(boxes.get(n).offer(() -> new byte[]{(byte) (n + 10)}));
            var detached = boxes.get(2);
            detached.handlerRemoved(probe.context);
            assertEquals(0, detached.stats().queued());
            probe.pump();
            assertEquals(java.util.List.of(0, 10, 3, 13, 5, 15), probe.writes);
            assertTrue(boxes.get(5).offer(frame(25)));
            assertTrue(boxes.get(0).offer(frame(20)));
            assertEquals(1, probe.timers.size());
            probe.timers.removeFirst().run();
            probe.pump();
            assertEquals(java.util.List.of(0, 10, 3, 13, 5, 15, 1, 4, 25, 20), probe.writes);
            assertTrue(boxes.stream().allMatch(box -> box.stats().queued() == 0));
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
