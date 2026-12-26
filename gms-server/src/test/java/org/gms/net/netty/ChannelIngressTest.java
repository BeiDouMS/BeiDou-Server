package org.gms.net.netty;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.timeout.IdleStateEvent;
import io.netty.util.ReferenceCounted;
import org.gms.net.opcodes.RecvOpcode;
import org.gms.net.packet.ByteBufInPacket;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.channels.ServerSocketChannel;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 只绑定回环临时端口。两个真实 NIO 连接共用一个事件循环，模拟阻塞 JDBC 调用，不访问业务库。 */
@Timeout(30)
class ChannelIngressTest {
    @Test void tokenBudgetRefillsGraduallyAndNeverExceedsTheBurst() {
        var rate = new ChannelIngress.PacketRate(0);
        long tick = ChannelIngress.PacketRate.TOKEN_NANOS;
        for (int i = 0; i < ChannelIngress.PacketRate.BURST; i++) assertTrue(rate.allow(0));
        assertFalse(rate.allow(tick - 1));
        assertTrue(rate.allow(tick));
        assertFalse(rate.allow(tick));
        for (int i = 0; i < ChannelIngress.PacketRate.BURST; i++) assertTrue(rate.allow(3000 * tick));
        assertFalse(rate.allow(3000 * tick));
    }

    @Test void slowSqlDoesNotStopAnotherClientAndEachSessionIsFifo() throws Exception {
        var blocked = new BlockedSql();
        try (var net = new Network()) {
            var slow = new Recorder(blocked.statement);
            var fast = new Recorder(null);
            var measurements = new ConcurrentLinkedQueue<Long>();
            var left = new ChannelIngress(slow, measurements::add);
            var right = new ChannelIngress(fast);
            var a = net.open(left);
            var b = net.open(right);
            assertSame(a.eventLoop(), b.eventLoop());
            try {
                fire(a, new Frame(1, 4));
                blocked.awaitStart();
                onLoop(a, () -> {
                    a.pipeline().fireChannelRead(new Frame(2, 4));
                    a.pipeline().fireUserEventTriggered(IdleStateEvent.ALL_IDLE_STATE_EVENT);
                    a.pipeline().fireChannelRead(new Frame(3, 4));
                });
                fire(b, new Frame(7, 4));
                await(() -> right.stats().processed() == 1);
                assertEquals(List.of("active", "7"), List.copyOf(fast.events));
                assertEquals(List.of("active", "1"), List.copyOf(slow.events));
                assertEquals(4, left.stats().queued());
            } finally {
                blocked.release();
            }
            await(() -> left.stats().processed() == 3);
            a.close().sync();
            b.close().sync();
            await(() -> left.stats().stopped() && right.stats().stopped());
            assertEquals(List.of("active", "1", "2", "idle", "3", "inactive"), List.copyOf(slow.events));
            assertFalse(slow.wrongThread.get() || fast.wrongThread.get());
            assertEquals(3, measurements.size());
            assertTrue(measurements.stream().allMatch(n -> n > 0));
            assertEquals(measurements.stream().mapToLong(Long::longValue).max().orElseThrow(), left.stats().maxWaitNanos());
            assertEquals(0, left.stats().queued());
            assertEquals(0, left.stats().bytes());
        }
    }

    @Test void packetAndByteWatermarksPauseAndResumeReading() throws Exception {
        try (var net = new Network()) {
            watermarks(net, 4, ChannelIngress.HIGH_PACKETS);
            watermarks(net, 32768, ChannelIngress.HIGH_BYTES / 32768);
        }
    }

    private static void watermarks(Network net, int size, int count) throws Exception {
        var sql = new BlockedSql();
        var input = new ChannelIngress(new Recorder(sql.statement));
        var channel = net.open(input);
        try {
            fill(channel, count, size, sql);
            assertFalse(channel.config().isAutoRead());
            assertEquals(1, input.stats().pauses());
            assertEquals(count, input.stats().queued());
            assertEquals(size * count, input.stats().bytes());
        } finally {
            sql.release();
        }
        await(() -> input.stats().queued() == 0 && channel.config().isAutoRead());
        assertEquals(count, input.stats().processed());
        assertFalse(input.stats().overloaded());
        channel.close().sync();
        await(() -> input.stats().stopped());
    }

    @Test void overflowsRejectTheConnectionAndReleaseEvenCoalescedFrames() throws Exception {
        try (var net = new Network()) {
            overflow(net, 4, ChannelIngress.MAX_PACKETS);
            overflow(net, 32768, ChannelIngress.MAX_BYTES / 32768);
        }
    }

    private static void overflow(Network net, int size, int count) throws Exception {
        var sql = new BlockedSql();
        var recorder = new Recorder(sql.statement);
        var input = new ChannelIngress(recorder);
        var channel = net.open(input);
        var refused = new Frame(50, size);
        List<Frame> accepted;
        try {
            accepted = fill(channel, count, size, sql);
            fire(channel, refused);
            assertTrue(channel.closeFuture().await(3, TimeUnit.SECONDS));
            assertTrue(input.stats().overloaded());
            assertEquals(count, input.stats().peakPackets());
            assertEquals(count * size, input.stats().peakBytes());
            assertEquals(1, input.stats().queued());
            assertEquals(0, refused.refCnt());
            assertEquals(1, accepted.getFirst().refCnt());
            assertTrue(accepted.stream().skip(1).allMatch(f -> f.refCnt() == 0));
        } finally {
            sql.release();
        }
        await(() -> input.stats().stopped());
        assertEquals(0, accepted.getFirst().refCnt());
        assertEquals(count, input.stats().accepted());
        assertEquals(count, input.stats().rejected());
        assertEquals(1, input.stats().processed());
        assertEquals(0, input.stats().queued());
        assertEquals(0, input.stats().bytes());
        assertEquals(List.of("active", "1", "inactive"), List.copyOf(recorder.events));
    }

    @Test void protocolFailureCancelsPendingWorkButFinishesCurrentTransactionBeforeOffline() throws Exception {
        try (var net = new Network()) {
            var sql = new BlockedSql();
            var recorder = new Recorder(sql.statement);
            var input = new ChannelIngress(recorder);
            var channel = net.open(input);
            try {
                fill(channel, 2, 4, sql);
                onLoop(channel, () -> channel.pipeline().fireExceptionCaught(new IOException()));
                assertTrue(channel.closeFuture().await(3, TimeUnit.SECONDS));
                assertEquals(List.of("active", "1"), List.copyOf(recorder.events));
                assertTrue(input.hasInFlight());
            } finally {
                sql.release();
            }
            await(() -> input.stats().stopped());
            assertEquals(List.of("active", "1", "error", "inactive"), List.copyOf(recorder.events));
            assertFalse(input.hasInFlight());
            assertEquals(1, input.stats().rejected());
            assertEquals(0, input.stats().queued());
            assertFalse(recorder.wrongThread.get());
        }
    }

    @Test void stalledBusinessIsClosedAndPendingWorkIsReleased() throws Exception {
        try (var net = new Network()) {
            var sql = new BlockedSql();
            var recorder = new Recorder(sql.statement);
            var input = new ChannelIngress(() -> recorder, null, ignored -> {}, TimeUnit.MILLISECONDS.toNanos(350));
            var channel = net.open(input);
            try {
                fill(channel, 2, 4, sql);
                assertTrue(channel.closeFuture().await(5, TimeUnit.SECONDS));
                assertEquals(1, input.stats().queued());
                assertTrue(input.stats().overloaded());
            } finally {
                sql.release();
            }
            await(() -> input.stats().stopped());
            assertEquals(List.of("active", "1", "inactive"), List.copyOf(recorder.events));
            assertEquals(0, input.stats().bytes());
        }
    }

    @Test void onlyTheCurrentPasswordPacketCanBorrowTimeAndLaterSqlStillTimesOut() throws Exception {
        var admitted = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var continued = new CountDownLatch(1);
        var sql = new CountDownLatch(1);
        var job = new FutureTask<>(() -> true);
        try (var net = new Network()) {
            var target = new ChannelInboundHandlerAdapter() {
                @Override public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
                    var input = (ChannelIngress) ctx.handler();
                    var frame = (Frame) msg;
                    int opcode = frame.readShort();
                    int position = frame.getPosition();
                    if (opcode != RecvOpcode.LOGIN_PASSWORD.getValue()) {
                        assertFalse(input.beginLoginVerification(job));
                        assertEquals(position, frame.getPosition());
                        return;
                    }
                    assertTrue(input.beginLoginVerification(job));
                    assertEquals(position, frame.getPosition());
                    admitted.countDown();
                    assertTrue(release.await(8, TimeUnit.SECONDS));
                    job.run();
                    assertTrue(input.finishLoginVerification(job));
                    assertFalse(input.beginLoginVerification(new FutureTask<>(() -> true)));
                    continued.countDown();
                    assertTrue(sql.await(8, TimeUnit.SECONDS));
                }
            };
            var input = new ChannelIngress(() -> target, null, ignored -> {}, TimeUnit.MILLISECONDS.toNanos(500));
            var channel = net.open(input);
            try {
                fire(channel, new Frame(RecvOpcode.MAGIC_ATTACK.getValue(), 4));
                // 消费者拿到的消息不保证从缓冲区下标零开始。
                fire(channel, new Frame(Unpooled.buffer(4).writeByte(0)
                        .writeShortLE(RecvOpcode.LOGIN_PASSWORD.getValue()).writeByte(42).skipBytes(1)));
                assertTrue(admitted.await(3, TimeUnit.SECONDS));
                assertFalse(input.finishLoginVerification(job));
                assertFalse(input.beginLoginVerification(new FutureTask<>(() -> true)));
                assertFalse(channel.closeFuture().await(1200, TimeUnit.MILLISECONDS));
                release.countDown();
                assertTrue(continued.await(3, TimeUnit.SECONDS));
                assertTrue(channel.closeFuture().await(4, TimeUnit.SECONDS));
                assertTrue(input.stats().overloaded());
            } finally {
                release.countDown();
                sql.countDown();
            }
            await(() -> input.stats().stopped());
            assertEquals(2, input.stats().processed());
            assertEquals(0, input.stats().bytes());
        }
    }

    @Test void closingOrStoppingACredentialWaitCancelsTheJobBeforeOffline() throws Exception {
        try (var net = new Network()) {
            for (boolean shutdown : new boolean[]{false, true}) {
                var ready = new CountDownLatch(1);
                var cancelled = new AtomicBoolean();
                var target = new ChannelInboundHandlerAdapter() {
                    @Override public void channelRead(ChannelHandlerContext ctx, Object msg) {
                        var input = (ChannelIngress) ctx.handler();
                        ((Frame) msg).readShort();
                        var task = new FutureTask<>(() -> true);
                        assertTrue(input.beginLoginVerification(task));
                        ready.countDown();
                        assertThrows(CancellationException.class, () -> task.get(5, TimeUnit.SECONDS));
                        assertFalse(input.finishLoginVerification(task));
                        cancelled.set(true);
                    }
                };
                var sessions = new ChannelSessions();
                var input = new ChannelIngress(target).trackedBy(sessions);
                var channel = net.open(input);
                var frame = new Frame(RecvOpcode.LOGIN_PASSWORD.getValue(), 2);
                fire(channel, frame);
                assertTrue(ready.await(3, TimeUnit.SECONDS));
                if (shutdown) sessions.closeAndAwait(3, TimeUnit.SECONDS);
                else channel.close().sync();
                await(() -> input.stats().stopped());
                assertTrue(cancelled.get());
                assertFalse(input.stats().overloaded());
                assertEquals(0, frame.refCnt());
            }
        }
    }

    @Test void rebindKeepsExistingSessionsUntilPermanentShutdown() throws Exception {
        var login = new LoginServer(0);
        var game = new ChannelServer(0, 0, 1);
        var first = ((LoginServerInitializer) login.initializer()).sessions();
        var second = ((ChannelServerInitializer) game.initializer()).sessions();
        assertSame(first, ((LoginServerInitializer) login.initializer()).sessions());
        assertSame(second, ((ChannelServerInitializer) game.initializer()).sessions());
        assertNotSame(first, second);
        try (var net = new Network()) {
            var loginInput = new ChannelIngress(new Recorder(null)).trackedBy(first);
            var channelInput = new ChannelIngress(new Recorder(null)).trackedBy(second);
            var a = net.open(loginInput);
            var b = net.open(channelInput);
            onLoop(a, () -> {});
            login.closeSessionsAndAwait();
            assertTrue(loginInput.stats().stopped());
            assertFalse(a.isActive());
            assertTrue(b.isActive());
            game.closeSessionsAndAwait();
            assertTrue(channelInput.stats().stopped());
            assertFalse(b.isActive());
        }
    }

    @Test void channelShutdownWaitsForActiveSqlAndOfflineSaveAndCanBeRetried() throws Exception {
        try (var net = new Network()) {
            var sessions = new ChannelSessions();
            var processing = new BlockedSql();
            var saving = new BlockedSql();
            var calls = new AtomicInteger();
            var worker = new ChannelInboundHandlerAdapter() {
                @Override public void channelRead(ChannelHandlerContext ctx, Object message) throws Exception {
                    calls.incrementAndGet();
                    processing.statement.execute();
                }

                @Override public void channelInactive(ChannelHandlerContext ctx) throws Exception {
                    saving.statement.execute(); // 模拟已经移出 PlayerStorage 后的离线存档
                }
            };
            var input = new ChannelIngress(worker).trackedBy(sessions);
            var channel = net.open(input);
            try {
                fill(channel, 2, 4, processing);
                assertThrows(IllegalStateException.class, () -> sessions.closeAndAwait(100, TimeUnit.MILLISECONDS));
                assertTrue(sessions.closing());
                assertFalse(input.stats().stopped());
                var late = new ChannelIngress(() -> new Recorder(null),
                        (ctx, target, ignored) -> calls.incrementAndGet()).trackedBy(sessions);
                var denied = net.open(late, false);
                assertTrue(denied.closeFuture().await(3, TimeUnit.SECONDS));
                processing.release();
                saving.awaitStart();
                assertThrows(IllegalStateException.class, () -> sessions.closeAndAwait(100, TimeUnit.MILLISECONDS));
                assertFalse(input.stats().stopped());
            } finally {
                processing.release();
                saving.release();
            }
            sessions.closeAndAwait(3, TimeUnit.SECONDS);
            sessions.closeAndAwait(1, TimeUnit.SECONDS);
            assertTrue(input.stats().stopped());
            assertEquals(1, calls.get());
            assertEquals(0, input.stats().queued());
            verify(saving.statement, times(1)).execute();
        }
    }

    @Test void channelShutdownRejectsWaitingForItsOwnConsumerOrEventLoop() throws Exception {
        try (var net = new Network()) {
            var sessions = new ChannelSessions();
            var denied = new AtomicInteger();
            Runnable check = () -> {
                assertThrows(IllegalStateException.class, () -> sessions.closeAndAwait(1, TimeUnit.SECONDS));
                if (!sessions.closing()) denied.incrementAndGet();
            };
            var worker = new ChannelInboundHandlerAdapter() {
                @Override public void channelRead(ChannelHandlerContext ctx, Object message) {
                    check.run();
                }
            };
            var input = new ChannelIngress(worker).trackedBy(sessions);
            var channel = net.open(input);
            onLoop(channel, check);
            fire(channel, new Frame(7, 4));
            await(() -> input.stats().processed() == 1);
            assertEquals(2, denied.get());
            sessions.closeAndAwait(3, TimeUnit.SECONDS);
            assertTrue(input.stats().stopped());
        }
    }

    @Test void admissionTimeoutCannotInstallAStaleSession() throws Exception {
        try (var net = new Network()) {
            var recorder = new Recorder(null);
            var waiting = new CountDownLatch(1);
            var installations = new AtomicInteger();
            var late = new ChannelIngress(() -> {
                try {
                    if (!waiting.await(8, TimeUnit.SECONDS)) throw new IllegalStateException();
                } catch (InterruptedException interrupted) {
                    throw new IllegalStateException(interrupted);
                }
                return recorder;
            }, (ctx, target, ignored) -> installations.incrementAndGet(), ignored -> {}, TimeUnit.MILLISECONDS.toNanos(200));
            var channel = net.open(late, false);
            try {
                assertTrue(channel.closeFuture().await(5, TimeUnit.SECONDS));
                assertTrue(late.stats().overloaded());
            } finally {
                waiting.countDown();
            }
            await(() -> late.stats().stopped());
            assertEquals(List.of("inactive"), List.copyOf(recorder.events));
            assertEquals(0, installations.get());
        }
    }

    @Test void admissionIsOffLoopAndOnlyInstallsOnTheLiveTransport() throws Exception {
        try (var net = new Network()) {
            var recorder = new Recorder(null);
            var onIo = new AtomicBoolean();
            var offIo = new AtomicBoolean();
            var input = new ChannelIngress(() -> {
                offIo.set(Thread.currentThread().isVirtual());
                return recorder;
            }, (ctx, target, ignored) -> onIo.set(ctx.executor().inEventLoop() && !ctx.channel().config().isAutoRead()));
            var channel = net.open(input, false);
            await(() -> recorder.events.contains("active"));
            assertTrue(offIo.get() && onIo.get() && channel.config().isAutoRead());
            input.stopAccepting();
            var rejected = new Frame(9, 8);
            fire(channel, rejected);
            assertEquals(0, rejected.refCnt());
            assertTrue(channel.isActive());
            channel.close().sync();
            await(() -> input.stats().stopped());
            assertEquals(List.of("active", "inactive"), List.copyOf(recorder.events));

            var installations = new AtomicInteger();
            var denied = new ChannelIngress(() -> null, (ctx, target, ignored) -> installations.incrementAndGet());
            var refused = net.open(denied, false);
            assertTrue(refused.closeFuture().await(3, TimeUnit.SECONDS));
            await(() -> denied.stats().stopped());

            var waiting = new CountDownLatch(1);
            var started = new CountDownLatch(1);
            var delayed = new Recorder(null);
            var late = new ChannelIngress(() -> {
                started.countDown();
                try {
                    if (!waiting.await(8, TimeUnit.SECONDS)) throw new IllegalStateException();
                } catch (InterruptedException interrupted) {
                    throw new IllegalStateException(interrupted);
                }
                return delayed;
            }, (ctx, target, ignored) -> installations.incrementAndGet());
            var abandoned = net.open(late, false);
            try {
                assertTrue(started.await(3, TimeUnit.SECONDS));
                abandoned.close().sync();
            } finally {
                waiting.countDown();
            }
            await(() -> late.stats().stopped());
            assertEquals(List.of("inactive"), List.copyOf(delayed.events));
            assertEquals(0, installations.get());
        }
    }

    private static List<Frame> fill(NioSocketChannel channel, int count, int size, BlockedSql sql) throws Exception {
        var frames = new ArrayList<Frame>();
        for (int i = 1; i <= count; i++) frames.add(new Frame(i, size));
        fire(channel, frames.getFirst());
        sql.awaitStart();
        onLoop(channel, () -> frames.stream().skip(1).forEach(channel.pipeline()::fireChannelRead));
        return frames;
    }

    private static void fire(NioSocketChannel channel, Frame frame) throws Exception {
        onLoop(channel, () -> channel.pipeline().fireChannelRead(frame));
    }

    private static void onLoop(NioSocketChannel channel, Runnable action) throws Exception {
        var task = channel.eventLoop().submit(action);
        assertTrue(task.await(3, TimeUnit.SECONDS));
        assertTrue(task.isSuccess(), () -> String.valueOf(task.cause()));
    }

    private static void await(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) Thread.sleep(5);
        assertTrue(condition.getAsBoolean());
    }

    private static final class BlockedSql {
        final CountDownLatch started = new CountDownLatch(1);
        final CountDownLatch done = new CountDownLatch(1);
        final PreparedStatement statement = mock(PreparedStatement.class);

        BlockedSql() throws Exception {
            when(statement.execute()).thenAnswer(invocation -> {
                started.countDown();
                assertTrue(done.await(12, TimeUnit.SECONDS));
                return true;
            });
        }

        void awaitStart() throws InterruptedException {
            assertTrue(started.await(3, TimeUnit.SECONDS));
        }

        void release() {
            done.countDown();
        }
    }

    private static final class Recorder extends ChannelInboundHandlerAdapter {
        final ConcurrentLinkedQueue<String> events = new ConcurrentLinkedQueue<>();
        final AtomicBoolean wrongThread = new AtomicBoolean();
        final PreparedStatement statement;

        Recorder(PreparedStatement statement) {
            this.statement = statement;
        }

        void record(ChannelHandlerContext ctx, String event) {
            if (ctx.executor().inEventLoop() || !Thread.currentThread().isVirtual()) wrongThread.set(true);
            events.add(event);
        }

        @Override public void channelActive(ChannelHandlerContext ctx) { record(ctx, "active"); }
        @Override public void userEventTriggered(ChannelHandlerContext ctx, Object event) { record(ctx, "idle"); }
        @Override public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) { record(ctx, "error"); }
        @Override public void channelInactive(ChannelHandlerContext ctx) { record(ctx, "inactive"); }

        @Override public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
            short value = ((Frame) msg).readShort();
            record(ctx, Short.toString(value));
            if (value == 1 && statement != null) statement.execute();
        }
    }

    private static final class Frame extends ByteBufInPacket implements ReferenceCounted {
        final ByteBuf buffer;
        Frame(int value, int size) { this(Unpooled.buffer(size).writeShortLE(value).writeZero(size - 2)); }
        Frame(ByteBuf buffer) { super(buffer); this.buffer = buffer; }
        @Override public int refCnt() { return buffer.refCnt(); }
        @Override public ReferenceCounted retain() { buffer.retain(); return this; }
        @Override public ReferenceCounted retain(int count) { buffer.retain(count); return this; }
        @Override public ReferenceCounted touch() { buffer.touch(); return this; }
        @Override public ReferenceCounted touch(Object hint) { buffer.touch(hint); return this; }
        @Override public boolean release() { return buffer.release(); }
        @Override public boolean release(int count) { return buffer.release(count); }
    }

    private static final class Network implements AutoCloseable {
        final NioEventLoopGroup loop = new NioEventLoopGroup(1);
        final ServerSocketChannel listener;
        final List<Socket> peers = new ArrayList<>();
        final List<NioSocketChannel> channels = new ArrayList<>();

        Network() throws IOException {
            listener = ServerSocketChannel.open();
            listener.bind(new InetSocketAddress("127.0.0.1", 0));
        }

        NioSocketChannel open(ChannelIngress ingress) throws Exception { return open(ingress, true); }

        NioSocketChannel open(ChannelIngress ingress, boolean read) throws Exception {
            var socket = new Socket();
            peers.add(socket);
            socket.connect(listener.getLocalAddress(), 3000);
            var channel = new NioSocketChannel(listener.accept());
            channels.add(channel);
            channel.config().setAutoRead(read);
            channel.pipeline().addLast("Client", ingress);
            loop.register(channel).sync();
            return channel;
        }

        @Override public void close() throws IOException {
            for (var channel : channels) channel.close().awaitUninterruptibly();
            for (var peer : peers) peer.close();
            listener.close();
            loop.shutdownGracefully(0, 2, TimeUnit.SECONDS).awaitUninterruptibly();
        }
    }
}
