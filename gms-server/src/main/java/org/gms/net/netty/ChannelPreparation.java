package org.gms.net.netty;

import io.netty.buffer.ByteBuf;
import io.netty.channel.embedded.EmbeddedChannel;
import org.gms.net.encryption.ClientCyphers;
import org.gms.net.encryption.InitializationVector;
import org.gms.net.encryption.PacketCodec;
import org.gms.net.encryption.protocol.ProtocolFactory;
import org.gms.net.packet.Packet;

import java.util.concurrent.TimeUnit;
import java.util.function.IntSupplier;

/**
 * 首个频道监听前初始化批量写出路径。合成数据只经过独立内存通道，
 * 不创建账号、地图、数据库连接或套接字，也不接触玩家的协议状态。
 */
public final class ChannelPreparation {
    private ChannelPreparation() {}

    private static final Once STARTUP = new Once();

    public static int prepare() {
        return STARTUP.run(() -> exercise(512));
    }

    // 初始化失败不污染 JVM 的类加载状态，恢复监听时可在同一进程重试。
    static final class Once {
        private int frames;

        synchronized int run(IntSupplier prepare) {
            if (frames == 0) frames = prepare.getAsInt();
            return frames;
        }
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
