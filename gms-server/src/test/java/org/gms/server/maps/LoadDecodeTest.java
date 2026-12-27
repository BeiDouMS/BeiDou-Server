package org.gms.server.maps;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.util.concurrent.EventExecutor;
import io.netty.util.concurrent.EventExecutorGroup;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(30)
@ExtendWith(OfflineGameContext.class)
class LoadDecodeTest {
    private final AtomicReference<Throwable> failure = new AtomicReference<>();

    private static void await(CountDownLatch latch) throws IOException {
        try {
            if (!latch.await(8, SECONDS)) throw new IOException("Missing signal");
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IOException(error);
        }
    }

    private static void stop(EventExecutorGroup group) {
        assertTrue(group.shutdownGracefully(0, 5, SECONDS).awaitUninterruptibly(8, SECONDS));
    }

    private static void drain(EventExecutor worker, EmbeddedChannel channel) throws Exception {
        worker.submit(() -> {}).get(5, SECONDS);
        channel.runPendingTasks();
    }

    private static Encrypted083PeerTest.Link handshake(NioEventLoopGroup io, ServerSocketChannel listener,
                                                       SocketChannel socket) throws Exception {
        socket.socket().setSoTimeout(5000);
        socket.socket().setTcpNoDelay(true);
        return new Encrypted083PeerTest.Link(io, listener, socket.socket());
    }

    @Test void stalledRealDecoderDoesNotBlockSameSocketWriteOrItsCompletion() throws Exception {
        var io = new NioEventLoopGroup(1);
        var workers = LoadDecode.workers(1);
        var decoder = workers.next();
        var busy = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        var closed = new CountDownLatch(1);
        var decoded = new AtomicInteger();
        try (var listener = ServerSocketChannel.open()) {
            listener.bind(new InetSocketAddress("127.0.0.1", 0));
            try (var socket = SocketChannel.open(listener.getLocalAddress());
                 var server = handshake(io, listener, socket)) {
                var client = new NioSocketChannel(socket);
                client.config().setRecvByteBufAllocator(EncryptedLoadClient.fairReads());
                byte[] reply = {5, 4, 3, 2, 1};
                var bridge = new LoadDecode(decoder, input -> {
                    assertTrue(decoder.inEventLoop());
                    assertFalse(client.eventLoop().inEventLoop());
                    while (input.isReadable()) {
                        var message = server.wire.tryReceive(input);
                        if (message == null) return;
                        busy.countDown();
                        await(resume);
                        assertArrayEquals(reply, message);
                        decoded.incrementAndGet();
                    }
                }, closed::countDown, failure);
                client.pipeline().addLast(bridge);
                io.register(client).sync();
                try {
                    assertTrue(server.outbox.offer(() -> reply));
                    await(busy);
                    byte[] request = {2, 3, 4, 5};
                    var write = client.writeAndFlush(server.wire.encode(request));
                    assertTrue(write.await(5, SECONDS));
                    assertTrue(write.isSuccess());
                    assertArrayEquals(request, server.received.poll(5, SECONDS));
                    assertEquals(0, decoded.get());
                    client.close().sync();
                    assertEquals(1, closed.getCount());
                    resume.countDown();
                    await(closed);
                    assertEquals(1, decoded.get());
                    assertNull(failure.get());
                    assertNull(server.failure.get());
                } finally {
                    resume.countDown();
                    client.close().syncUninterruptibly();
                }
            }
        } finally {
            resume.countDown();
            stop(io);
            stop(workers);
        }
    }

    @Test void pausesAtFourChunksAndResumesOnTheOriginalLoopInFifoOrder() throws Exception {
        var workers = LoadDecode.workers(2);
        var decoder = workers.next();
        var resume = new CountDownLatch(1);
        var arrivals = new ArrayList<Integer>();
        var bridge = new LoadDecode(decoder, block -> {
            assertTrue(decoder.inEventLoop());
            await(resume);
            arrivals.add(block.readInt());
        }, () -> {}, failure);
        var channel = new EmbeddedChannel(bridge);
        var chunks = new ArrayList<ByteBuf>();
        try {
            for (int i = 0; i < 4; i++) {
                var block = Unpooled.buffer(4).writeInt(i);
                chunks.add(block);
                channel.writeInbound(block);
            }
            assertFalse(channel.config().isAutoRead());
            assertEquals(4, bridge.pending());
            assertEquals(4, bridge.peak());
            assertEquals(1, bridge.pauses());
            resume.countDown();
            drain(decoder, channel);
            assertTrue(channel.config().isAutoRead());
            channel.writeInbound(Unpooled.buffer(4).writeInt(4));
            drain(decoder, channel);
            assertEquals(List.of(0, 1, 2, 3, 4), arrivals);
            assertEquals(5, bridge.blocks());
            assertEquals(5, bridge.decoded());
            assertEquals(0, bridge.pending());
            assertTrue(bridge.maxWait() > 0);
            for (var block : chunks) assertEquals(0, block.refCnt());
            assertNull(failure.get());
        } finally {
            resume.countDown();
            channel.finishAndReleaseAll();
            stop(workers);
        }
    }

    @Test void maximumFrameMayStraddleManyReadsAndShareItsLastBlock() throws Exception {
        var workers = LoadDecode.workers(1);
        var decoder = workers.next();
        var sizes = new ArrayList<Integer>();
        var bridge = new LoadDecode(decoder, input -> {
            while (input.readableBytes() >= 4) {
                int size = input.getInt(input.readerIndex());
                if (input.readableBytes() < 4 + size) return;
                sizes.add(size);
                input.skipBytes(4 + size);
            }
        }, () -> {}, failure);
        var channel = new EmbeddedChannel(bridge);
        var stream = Unpooled.buffer().writeInt(65535).writeZero(65535).writeInt(2).writeShort(8);
        try {
            channel.writeInbound(stream.readBytes(1));
            drain(decoder, channel);
            while (stream.isReadable()) {
                var block = stream.readBytes(Math.min(LoadDecode.BLOCK, stream.readableBytes()));
                channel.writeInbound(block);
                drain(decoder, channel);
                assertEquals(0, block.refCnt());
            }
            assertEquals(List.of(65535, 2), sizes);
            assertNull(failure.get());
            channel.writeInbound(Unpooled.buffer(1).writeByte(1));
            channel.close();
            drain(decoder, channel);
            assertInstanceOf(IOException.class, failure.get());
        } finally {
            stream.release();
            channel.finishAndReleaseAll();
            stop(workers);
        }
    }

    @Test void decodingFailureReleasesQueuedChunksAndPreservesTheFirstError() throws Exception {
        var workers = LoadDecode.workers(1);
        var decoder = workers.next();
        var resume = new CountDownLatch(1);
        var problem = new IOException("bad frame");
        var bridge = new LoadDecode(decoder, input -> {
            await(resume);
            throw problem;
        }, () -> fail("short read"), failure);
        var channel = new EmbeddedChannel(bridge);
        var first = Unpooled.buffer(4).writeInt(1);
        var second = Unpooled.buffer(4).writeInt(2);
        try {
            channel.writeInbound(first, second);
            resume.countDown();
            drain(decoder, channel);
            assertSame(problem, failure.get());
            assertEquals(0, bridge.pending());
            assertEquals(0, first.refCnt());
            assertEquals(0, second.refCnt());
        } finally {
            resume.countDown();
            channel.finishAndReleaseAll();
            stop(workers);
        }
    }

    @Test void rejectedHandoffDoesNotLeakOrDecodeOnTheReader() {
        assertThrows(IllegalArgumentException.class, () -> LoadDecode.workers(0));
        assertThrows(IllegalArgumentException.class, () -> LoadDecode.workers(33));
        var workers = LoadDecode.workers(1);
        var bridge = new LoadDecode(workers.next(), input -> fail(), () -> {}, failure);
        stop(workers);
        var channel = new EmbeddedChannel(bridge);
        var rejected = Unpooled.buffer(4).writeInt(1);
        try {
            channel.writeInbound(rejected);
            assertNotNull(failure.get());
            assertEquals(0, rejected.refCnt());
            assertEquals(0, bridge.pending());
            assertEquals(0, bridge.decoded());
        } finally {
            channel.finishAndReleaseAll();
        }
    }
}
