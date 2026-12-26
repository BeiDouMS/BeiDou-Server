package org.gms.server.maps;

import io.netty.buffer.Unpooled;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.net.packet.InPacket;

import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** 隔离服专用。只允许每个预建角色提交一次，由调用方先校验阶段。计数边界为业务接收到处理器返回。 */
final class ScratchLoginQueue implements AutoCloseable {
    private static final int MAX_REQUEST_BYTES = 256;
    private final ThreadPoolExecutor workers;
    private final AtomicInteger requests = new AtomicInteger();
    private final AtomicInteger approved = new AtomicInteger();
    private final AtomicInteger outstanding = new AtomicInteger();
    private final AtomicInteger running = new AtomicInteger();
    private final AtomicInteger peakOutstanding = new AtomicInteger();
    private final AtomicInteger peakWorkers = new AtomicInteger();
    private final AtomicLong first = new AtomicLong(Long.MAX_VALUE);
    private final AtomicLong last = new AtomicLong(Long.MIN_VALUE);
    private final AtomicLong maxWait = new AtomicLong();

    @FunctionalInterface
    interface Handler {
        void process(InPacket request) throws Exception;
    }

    record Stats(int requests, int approved, int inFlight, int peakInFlight, int peakWorkers,
                 double arrivalMs, double maxWaitMs) {}

    ScratchLoginQueue(int players, int threads, ThreadFactory factory) {
        if (players < 1 || players > 1000 || threads < 1 || threads > 16) throw new IllegalArgumentException();
        workers = new ThreadPoolExecutor(threads, threads, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(players), factory);
    }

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

    void submit(InPacket request, Handler handler, Consumer<Throwable> failure) {
        long arrival = System.nanoTime();
        byte[] copy = copy(request);
        first.accumulateAndGet(arrival, Math::min);
        last.accumulateAndGet(arrival, Math::max);
        requests.incrementAndGet();
        peakOutstanding.accumulateAndGet(outstanding.incrementAndGet(), Math::max);
        try {
            workers.execute(() -> {
                try {
                    if (workers.isShutdown()) {
                        Arrays.fill(copy, (byte) 0);
                        return;
                    }
                    maxWait.accumulateAndGet(System.nanoTime() - arrival, Math::max);
                    peakWorkers.accumulateAndGet(running.incrementAndGet(), Math::max);
                    try {
                        process(copy, handler);
                        approved.incrementAndGet();
                    } finally {
                        running.decrementAndGet();
                    }
                } catch (Throwable problem) {
                    failure.accept(problem);
                } finally {
                    outstanding.decrementAndGet();
                }
            });
        } catch (RuntimeException | Error rejected) {
            Arrays.fill(copy, (byte) 0);
            outstanding.decrementAndGet();
            throw rejected;
        }
    }

    Stats stats() {
        int count = requests.get();
        return new Stats(count, approved.get(), outstanding.get(), peakOutstanding.get(), peakWorkers.get(),
                count == 0 ? 0 : (last.get() - first.get()) / 1e6, maxWait.get() / 1e6);
    }

    void stopAccepting() {
        workers.shutdown();
    }

    @Override public void close() {
        stopAccepting();
        // 不允许 shutdownNow 丢弃持有副本的任务。在途工作完成后，剩余任务只擦除副本。
        boolean interrupted = false;
        while (!workers.isTerminated()) {
            try {
                workers.awaitTermination(30, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) Thread.currentThread().interrupt();
    }
}
