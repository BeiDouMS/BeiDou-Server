package org.gms.net.netty;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCounted;
import org.gms.net.encryption.ClientCyphers;
import org.gms.net.encryption.InitializationVector;
import org.gms.net.encryption.PacketCodec;
import org.gms.net.encryption.protocol.ProtocolFactory;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.Packet;

import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.IntSupplier;

/**
 * 首个频道监听前初始化入站交接和批量写出路径。合成数据只经过独立内存通道，
 * 不创建账号、地图、数据库连接或套接字，也不接触玩家的协议状态。
 */
public final class ChannelPreparation {
    private ChannelPreparation() {}

    private static final Once STARTUP = new Once();

    public static int prepare() {
        return STARTUP.prepare(() -> exercise(512), () -> {
            int frames = exercise(256);
            // 多次走连接创建、虚拟线程唤醒和队列交接。每个消费者仍低于实际突发配额，
            // 不投递游戏指令，不改变 512 批的总编码量，也不并发占用线上连接名额。
            for (int i = 0; i < 32; i++) frames += handoff().frames();
            return frames;
        });
    }

    // 初始化失败不污染 JVM 的类加载状态，恢复监听时可在同一进程重试。
    static final class Once {
        private final ReentrantLock lock = new ReentrantLock();
        private volatile int frames;

        int prepare(IntSupplier outbound, IntSupplier duplex) {
            if (!Thread.currentThread().isVirtual()) return run(duplex);
            // JDK 21 中上层监听控制可能持有 synchronized。只有一个载体时既不能
            // 等另一个虚拟消费者，也不能等待正在交接的启动线程释放锁。
            if (frames != 0) return frames;
            if (!lock.tryLock()) return outbound.getAsInt();
            try {
                if (frames == 0) frames = outbound.getAsInt();
                return frames;
            } finally {
                lock.unlock();
            }
        }

        int run(IntSupplier prepare) {
            lock.lock();
            try {
                if (frames == 0) frames = prepare.getAsInt();
                return frames;
            } finally {
                lock.unlock();
            }
        }
    }

    record Handoff(int frames, ChannelIngress.Stats ingress) {}

    // 让真实的消费、拒收和丢弃路径都能释放准备包。普通 ByteBufInPacket 不转发引用计数。
    static final class Sequence extends ByteBufInPacket implements ReferenceCounted {
        private final ByteBuf data;

        Sequence(int value) {
            this(Unpooled.buffer(Integer.BYTES, Integer.BYTES).writeIntLE(value));
        }

        private Sequence(ByteBuf data) {
            super(data);
            this.data = data;
        }

        @Override public int refCnt() { return data.refCnt(); }
        @Override public Sequence retain() { data.retain(); return this; }
        @Override public Sequence retain(int increment) { data.retain(increment); return this; }
        @Override public Sequence touch() { data.touch(); return this; }
        @Override public Sequence touch(Object hint) { data.touch(hint); return this; }
        @Override public boolean release() { return data.release(); }
        @Override public boolean release(int decrement) { return data.release(decrement); }
    }

    // 每 16 次有序投递确认一次，累计 96 次后写出两批。内存写通道只由当前消费者操作。
    // 入站只有本地序号，没有玩家、技能或可分派的游戏处理器。
    static Handoff handoff() {
        try {
            return runHandoff();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }

    private static Handoff runHandoff() throws InterruptedException {
        final int requests = 384;
        final int wave = 16;
        var done = new Semaphore(0);
        var receiver = new ChannelInboundHandlerAdapter() {
            int sequence, frames;
            Throwable failure;

            @Override public void channelRead(ChannelHandlerContext context, Object message) {
                if (!Thread.currentThread().isVirtual() || ((InPacket) message).readInt() != sequence++) {
                    throw new IllegalStateException();
                }
                if (sequence % wave == 0) {
                    if (sequence % 96 == 0) frames += exercise(2);
                    done.release();
                }
            }

            @Override public void exceptionCaught(ChannelHandlerContext context, Throwable cause) {
                failure = cause;
                done.release();
            }
        };
        var ingress = new ChannelIngress(receiver);
        var input = new EmbeddedChannel(ingress);
        try {
            for (int i = 0; i < requests; i++) {
                input.pipeline().fireChannelRead(new Sequence(i));
                if ((i + 1) % wave == 0) {
                    if (!done.tryAcquire(10, TimeUnit.SECONDS)) throw new IllegalStateException();
                    if (receiver.failure != null) throw new IllegalStateException(receiver.failure);
                }
            }
        } finally {
            try {
                input.finishAndReleaseAll();
            } finally {
                ingress.awaitStopped(10_000);
            }
        }
        var stats = ingress.stats();
        if (stats.processed() != requests || stats.rejected() != 0 || stats.overloaded()) {
            throw new IllegalStateException();
        }
        return new Handoff(receiver.frames, stats);
    }

    static int exercise(int batches) {
        return Math.toIntExact(prime(batches).written());
    }

    // 仍然只编码原先的帧数。每轮拆成多次短批，覆盖首帧、合并、个人回包和按积压唤醒。
    // 仅反复跑满 128 帧时，窗口调度、写入和 flush 在第一个大地图进入前各只执行 512 次。
    private static final int[] WAVES = {1, 3, 4, 8, 16, 32};

    static ChannelOutbox.Stats prime(int batches) {
        var transport = new EmbeddedChannel();
        transport.freezeTime();
        var outbox = new ChannelOutbox(transport);
        var session = ClientCyphers.of(InitializationVector.generateSend(), InitializationVector.generateReceive());
        try {
            transport.pipeline().addLast(new PacketCodec(new ProtocolFactory(session)), outbox);
            var small = ChannelOutbox.Frame.of(() -> new byte[48]);
            var large = ChannelOutbox.Frame.of(() -> new byte[221]);
            Packet response = () -> new byte[48];
            for (int batch = 0; batch < batches; batch++) {
                int position = 0;
                for (int wave = 0; position < ChannelOutbox.SLICE; wave++) {
                    int end = Math.min(ChannelOutbox.SLICE, position + WAVES[wave % WAVES.length]);
                    while (position < end) {
                        // 第 3 帧与第 17 帧分别模拟落在合并窗口内和空队列上的独立回包。
                        int index = position++ % 64;
                        Packet packet = index == 2 || index == 16 ? response : (index & 1) == 0 ? small : large;
                        if (!outbox.offer(packet)) throw new IllegalStateException();
                    }
                    // 只推进 EmbeddedChannel 自己的时间，不让启动线程等待真实的合并窗口。
                    transport.runPendingTasks();
                    transport.advanceTimeBy(10, TimeUnit.MILLISECONDS);
                    transport.runScheduledPendingTasks();
                    transport.checkException();
                }
                int bytes = 0;
                ByteBuf encoded;
                while ((encoded = transport.readOutbound()) != null) {
                    try {
                        bytes += encoded.readableBytes();
                    } finally {
                        encoded.release();
                    }
                }
                if (bytes != ChannelOutbox.SLICE / 2 * (48 + 221 + 8)) {
                    throw new IllegalStateException();
                }
            }
            return outbox.stats();
        } finally {
            transport.finishAndReleaseAll();
        }
    }
}
