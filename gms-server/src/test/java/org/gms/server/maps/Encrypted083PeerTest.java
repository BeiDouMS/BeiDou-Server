package org.gms.server.maps;

import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioSocketChannel;
import org.gms.client.Client;
import org.gms.net.netty.ChannelIngress;
import org.gms.net.netty.ChannelOutbox;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.Packet;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.EOFException;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.channels.ServerSocketChannel;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** 使用真实 NIO channel 和生产 PacketCodec 双向验收，不启动游戏、访问账号或加载资源。 */
@ExtendWith(OfflineGameContext.class)
@Timeout(30)
class Encrypted083PeerTest {
    private static final int[] LENGTHS = {2, 13, 24, 96, 13, 97, 255, 256, 1024, 4097, 24, 33};

    private static byte[] packet(int sequence, int stream) {
        byte[] bytes = new byte[LENGTHS[sequence % LENGTHS.length]];
        for (int n = 0; n < bytes.length; n++) bytes[n] = (byte) (stream * 17 + sequence * 3 + n);
        return bytes;
    }

    static Socket connect(ServerSocketChannel listener) throws IOException {
        Socket socket = new Socket();
        try {
            socket.setSoTimeout(5000);
            socket.setTcpNoDelay(true);
            socket.connect(listener.getLocalAddress(), 5000);
            return socket;
        } catch (IOException | RuntimeException failure) {
            socket.close();
            throw failure;
        }
    }

    @FunctionalInterface
    interface Work {
        void execute() throws Exception;
    }

    static final class Link implements AutoCloseable {
        final NioSocketChannel channel;
        final ChannelOutbox outbox;
        final ArrayBlockingQueue<byte[]> received = new ArrayBlockingQueue<>(32);
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final Encrypted083Peer wire;
        final CountDownLatch offline;
        boolean registered;

        Link(NioEventLoopGroup loop, ServerSocketChannel listener, Socket socket) throws Exception {
            this(loop, listener, socket, null);
        }

        Link(NioEventLoopGroup loop, ServerSocketChannel listener, Socket socket, Work work) throws Exception {
            offline = new CountDownLatch(work == null ? 0 : 1);
            channel = new NioSocketChannel(listener.accept());
            try {
                assertEquals(socket.getLocalSocketAddress(), channel.remoteAddress());
                var handshake = new Encrypted083Peer.Handshake();
                outbox = new ChannelOutbox(channel);
                var target = new SimpleChannelInboundHandler<InPacket>() {
                    @Override protected void channelRead0(ChannelHandlerContext ctx, InPacket incoming) throws Exception {
                        byte[] data = incoming.getBytes();
                        if (work != null) {
                            assertFalse(ctx.executor().inEventLoop());
                            work.execute();
                            assertTrue(outbox.offer(() -> data));
                        }
                        received.add(data);
                    }

                    @Override public void channelInactive(ChannelHandlerContext ctx) throws Exception {
                        if (work == null) super.channelInactive(ctx);
                        else offline.countDown();
                    }

                    @Override public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
                        failure.compareAndSet(null, cause);
                        if (ctx.channel().isOpen()) ctx.close();
                    }
                };
                channel.pipeline().addLast(handshake.codec(), outbox, work == null ? target : new ChannelIngress(target));
                loop.register(channel).sync();
                registered = true;
                Client server = Client.createMock();
                handshake.hello(channel, server);
                wire = new Encrypted083Peer(socket);
                assertThrows(IllegalStateException.class, () -> handshake.hello(channel, server));
            } catch (Exception | Error e) {
                close();
                throw e;
            }
        }

        @Override public void close() {
            if (registered) {
                if (channel.isOpen()) channel.close().syncUninterruptibly();
                // 关闭网络连接只触发离线处理。等消费端结束，避免回调投到已退出的事件循环。
                try {
                    assertTrue(offline.await(5, TimeUnit.SECONDS));
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(interrupted);
                }
            } else channel.unsafe().closeForcibly();
        }

        void request(int index, int stream) throws IOException {
            byte[] plain = packet(index, stream);
            if ((index & 1) == 0) wire.send(plain);
            else wire.send((Packet) () -> plain);
            assertArrayEquals(packet(index, stream), plain);
        }

        void verifyRequest(int index, int stream) throws InterruptedException {
            var actual = received.poll(5, TimeUnit.SECONDS);
            assertNull(failure.get());
            assertArrayEquals(packet(index, stream), actual);
        }
    }

    @Test
    void twoRealPipelinesReceiveIndependentInterleavedFramesInOrder() throws Exception {
        var loop = new NioEventLoopGroup(1);
        try (var listener = ServerSocketChannel.open()) {
            listener.bind(new InetSocketAddress("127.0.0.1", 0));
            try (var socketA = connect(listener);
                 var a = new Link(loop, listener, socketA);
                 var socketB = connect(listener);
                 var b = new Link(loop, listener, socketB)) {
                for (int index = 0; index < LENGTHS.length; index++) {
                    a.request(index, 1);
                    b.request(index + 1, 2);
                    // 同一广播快照须经两个独立的生产编码器，不允许一侧修改另一侧的内容。
                    byte[] plain = packet(index, 3);
                    var frame = ChannelOutbox.Frame.of(() -> plain);
                    assertTrue(a.outbox.offer(frame));
                    assertTrue(b.outbox.offer(frame));
                    assertTrue(b.outbox.offer(() -> plain));
                }
                byte[] retained = null;
                for (int index = 0; index < LENGTHS.length; index++) {
                    a.verifyRequest(index, 1);
                    b.verifyRequest(index + 1, 2);
                    var expected = packet(index, 3);
                    byte[] bytes = a.wire.receive();
                    assertArrayEquals(expected, bytes);
                    if (index == 1) retained = bytes;
                    assertArrayEquals(expected, b.wire.receiveReusable());
                    assertArrayEquals(expected, b.wire.receiveReusable());
                }
                assertArrayEquals(packet(1, 3), retained);
                assertTrue(a.received.isEmpty());
                assertTrue(b.received.isEmpty());
                assertNull(a.failure.get());
                assertNull(b.failure.get());
            }
        } finally {
            loop.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
        }
    }

    @Test
    void partialHeadersBodiesAndBatchedFramesAdvanceOnlyAfterACompletePacket() throws Exception {
        var loop = new NioEventLoopGroup(1);
        var pending = Unpooled.buffer();
        try (var listener = ServerSocketChannel.open()) {
            listener.bind(new InetSocketAddress("127.0.0.1", 0));
            try (Socket remote = connect(listener); var peer = new Link(loop, listener, remote)) {
                byte[] first = packet(1, 7);
                byte[] next = packet(9, 7);
                assertTrue(peer.outbox.offer(() -> first));
                assertTrue(peer.outbox.offer(() -> next));
                int size = 8 + first.length + next.length;
                byte[] frames = remote.getInputStream().readNBytes(size);
                assertEquals(size, frames.length);
                for (int i = 0; i < first.length + 3; i++) {
                    pending.writeByte(frames[i]);
                    assertNull(peer.wire.tryReceive(pending));
                    assertEquals(0, pending.readerIndex());
                }
                pending.writeBytes(frames, first.length + 3, size - first.length - 3);
                assertArrayEquals(first, peer.wire.tryReceive(pending));
                assertArrayEquals(next, peer.wire.tryReceive(pending));
                assertFalse(pending.isReadable());
            }
        } finally {
            pending.release();
            loop.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
        }
    }

    @Test
    void batchedFramesUseIndependentHeadersAndDrainBeforeClose() throws Exception {
        var loop = new NioEventLoopGroup(1);
        try (var listener = ServerSocketChannel.open()) {
            listener.bind(new InetSocketAddress("127.0.0.1", 0));
            try (Socket remote = connect(listener); var peer = new Link(loop, listener, remote)) {
                var batches = new AtomicInteger();
                var frames = new AtomicInteger();
                var future = peer.channel.eventLoop().submit(() -> {
                    var pipeline = peer.channel.pipeline();
                    pipeline.addBefore(pipeline.context(peer.outbox).name(), "observer",
                            new ChannelOutboundHandlerAdapter() {
                                @Override public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) {
                                    if (msg instanceof ChannelOutbox.Batch batch) {
                                        batches.incrementAndGet();
                                        frames.addAndGet(batch.count());
                                    }
                                    ctx.write(msg, promise);
                                }
                            });
                    for (int i = 0; i < 350; i++) {
                        byte[] plain = packet(i, 5);
                        assertTrue(peer.outbox.offer(ChannelOutbox.Frame.of(() -> plain)));
                    }
                    peer.outbox.finish();
                    assertFalse(peer.outbox.offer(() -> packet(351, 5)));
                });
                future.sync();
                for (int i = 0; i < 350; i++) assertArrayEquals(packet(i, 5), peer.wire.receive());
                assertTrue(peer.channel.closeFuture().await(5, TimeUnit.SECONDS));
                assertTrue(batches.get() > 1 && batches.get() < 350);
                assertTrue(frames.get() >= 340);
                assertEquals(350, peer.outbox.stats().written());
                assertEquals(0, peer.outbox.stats().queued());
            }
        } finally {
            loop.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
        }
    }

    @Test
    void incompleteHelloCannotStartASession() throws Exception {
        try (var listener = ServerSocketChannel.open()) {
            listener.bind(new InetSocketAddress("127.0.0.1", 0));
            try (Socket remote = connect(listener); var server = listener.accept()) {
                assertEquals(remote.getLocalSocketAddress(), server.getRemoteAddress());
                server.shutdownOutput();
                assertThrows(EOFException.class, () -> new Encrypted083Peer(remote));
            }
        }
    }
}
