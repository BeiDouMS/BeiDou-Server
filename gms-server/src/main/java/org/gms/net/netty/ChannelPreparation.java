package org.gms.net.netty;

import io.netty.buffer.ByteBuf;
import io.netty.channel.embedded.EmbeddedChannel;
import org.gms.net.encryption.ClientCyphers;
import org.gms.net.encryption.InitializationVector;
import org.gms.net.encryption.PacketCodec;
import org.gms.net.encryption.protocol.ProtocolFactory;

import java.util.concurrent.TimeUnit;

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

        synchronized int run(java.util.function.IntSupplier prepare) {
            if (frames == 0) frames = prepare.getAsInt();
            return frames;
        }
    }

    static int exercise(int batches) {
        var transport = new EmbeddedChannel();
        var outbox = new ChannelOutbox(transport);
        var session = ClientCyphers.of(InitializationVector.generateSend(), InitializationVector.generateReceive());
        try {
            transport.pipeline().addLast(new PacketCodec(new ProtocolFactory(session)), outbox);
            var small = ChannelOutbox.Frame.of(() -> new byte[48]);
            var large = ChannelOutbox.Frame.of(() -> new byte[221]);
            for (int batch = 0; batch < batches; batch++) {
                for (int n = 0; n < ChannelOutbox.SLICE; n++) {
                    if (!outbox.offer((n & 1) == 0 ? small : large)) throw new IllegalStateException();
                }
                // 只推进 EmbeddedChannel 自己的时间，排空广播窗口，无需 sleep。
                transport.advanceTimeBy(10, TimeUnit.MILLISECONDS);
                transport.runScheduledPendingTasks();
                transport.runPendingTasks();
                transport.checkException();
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
                    throw new IllegalStateException("Incomplete channel startup batch");
                }
            }
            return Math.toIntExact(outbox.stats().written());
        } finally {
            transport.finishAndReleaseAll();
        }
    }
}
