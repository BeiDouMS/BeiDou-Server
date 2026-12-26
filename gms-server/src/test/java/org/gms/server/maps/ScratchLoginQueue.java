package org.gms.server.maps;

import io.netty.buffer.Unpooled;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.net.packet.InPacket;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** 隔离服专用。只允许每个预建角色提交一次，由调用方先校验阶段。计数边界为业务接收到处理器返回。 */
final class ScratchLoginQueue implements AutoCloseable {
    private final java.util.concurrent.Phaser handlers = new java.util.concurrent.Phaser(1);
    private boolean closing;

    synchronized void stopAccepting() {
        if (!closing) {
            closing = true;
            handlers.arriveAndDeregister();
        }
    }

    @Override public void close() {
        stopAccepting();
        // 等待已获准的查库及校验离开绑定作用域后才能注销和清理临时库。保留中断标志。
        handlers.awaitAdvance(0);
    }

    private static final int MAX_REQUEST_BYTES = 256;
    private final AtomicInteger requests = new AtomicInteger();
    private final AtomicInteger approved = new AtomicInteger();
    private final AtomicInteger outstanding = new AtomicInteger();
    private final AtomicInteger peakOutstanding = new AtomicInteger();
    private final AtomicLong first = new AtomicLong(Long.MAX_VALUE);
    private final AtomicLong last = new AtomicLong(Long.MIN_VALUE);

    @FunctionalInterface
    interface Handler {
        void process(InPacket request) throws Exception;
    }

    record Stats(int requests, int approved, int inFlight, int peakInFlight, double arrivalMs) {}

    static byte[] copy(InPacket packet) {
        int length = packet.available();
        if (length < 2 || length > MAX_REQUEST_BYTES) throw new IllegalArgumentException("Invalid fixture frame size");
        return packet.readBytes(length);
    }

    static void process(byte[] copy, Handler handler) throws Exception {
        var buf = Unpooled.wrappedBuffer(copy);
        try {
            handler.process(new ByteBufInPacket(buf));
        } finally {
            buf.release();
            Arrays.fill(copy, (byte) 0);
        }
    }

    void dispatch(InPacket request, Handler handler) throws Exception {
        synchronized (this) {
            if (closing) throw new java.util.concurrent.RejectedExecutionException("Login fixture stopping");
            handlers.register();
        }
        try {
            runRequest(request, handler);
        } finally {
            handlers.arriveAndDeregister();
        }
    }

    private void runRequest(InPacket request, Handler handler) throws Exception {
        long arrival = System.nanoTime();
        byte[] copy = copy(request);
        first.accumulateAndGet(arrival, Math::min);
        last.accumulateAndGet(arrival, Math::max);
        requests.incrementAndGet();
        peakOutstanding.accumulateAndGet(outstanding.incrementAndGet(), Math::max);
        try {
            process(copy, handler);
            approved.incrementAndGet();
        } finally {
            outstanding.decrementAndGet();
        }
    }

    Stats stats() {
        int count = requests.get();
        return new Stats(count, approved.get(), outstanding.get(), peakOutstanding.get(),
                count == 0 ? 0 : (last.get() - first.get()) / 1e6);
    }
}
