package org.gms.net.netty;

import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.EventLoop;
import io.netty.util.concurrent.ScheduledFuture;
import org.gms.net.encryption.PacketCodec;
import org.gms.net.packet.ByteBufOutPacket;
import org.gms.net.packet.Packet;

import java.util.ArrayDeque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * 单个频道连接的有界 FIFO。发布端只入队，事件循环负责写、刷和恢复。
 * 所有封包必须依次通过各自连接的编码器，不能丢弃中间的状态包或移动片段。
 */
public final class ChannelOutbox extends ChannelInboundHandlerAdapter {
    static final int MAX_PACKETS = 8192;
    static final int MAX_BYTES = 1024 * 1024;
    static final int SLICE = 128;
    private static final int SLICE_BYTES = 64 * 1024;
    private static final int STALL_SECONDS = 5;

    /** 地图广播可复用不可变快照。083 编码器原地修改数组，因此每次编码独占副本。 */
    public static final class Frame implements Packet {
        private final byte[] content;

        private Frame(Packet source) {
            byte[] bytes = source.getBytes();
            content = source.getClass() == ByteBufOutPacket.class ? bytes : bytes.clone();
        }

        public static Frame of(Packet source) {
            return source instanceof Frame frame ? frame : new Frame(source);
        }

        @Override public byte[] getBytes() { return content.clone(); }
        private int bytes() { return content.length + 4; }
    }

    // 仅密集地图广播共用短窗口。每次 offer 仍入各自 FIFO，绝不跨会话复用加密结果。
    private static final long BURST_NANOS = TimeUnit.MILLISECONDS.toNanos(20);
    private static final int WINDOW_MS = 6;
    private static final ConcurrentHashMap<EventLoop, Window> WINDOWS = new ConcurrentHashMap<>();

    static final class Window implements Runnable {
        // 限制一次唤醒占用的连接数和耗时，避免同循环的读事件、心跳和关闭回调整窗等待。
        static final int MAX_SENDERS = 16;
        private static final long BUDGET = TimeUnit.MICROSECONDS.toNanos(500);
        private final EventLoop loop;
        private int connections;
        private ArrayDeque<ChannelOutbox> senders = new ArrayDeque<>();

        Window(EventLoop loop) {
            this.loop = loop;
        }

        synchronized void add(ChannelOutbox sender) {
            if (senders.isEmpty()) loop.schedule(this, WINDOW_MS, TimeUnit.MILLISECONDS);
            senders.addLast(sender);
        }

        // 只在本 EventLoop 访问。所有到期窗口和超出单连接额度的续写共用一条轮转队列。
        private final ArrayDeque<ChannelOutbox> ready = new ArrayDeque<>();
        private final Runnable continuation = this::drainWindow;
        private boolean draining;

        @Override public void run() {
            ArrayDeque<ChannelOutbox> batch;
            synchronized (this) {
                batch = senders;
                senders = new ArrayDeque<>(batch.size());
            }
            ready.addAll(batch);
            if (!draining && !ready.isEmpty()) {
                draining = true;
                drainWindow();
            }
        }

        // 调用点在 drain 内，始终持有连接所属事件循环。新消息仍由各自 FIFO 保证顺序。
        void resumeLater(ChannelOutbox sender) {
            ready.addLast(sender);
            if (!draining) {
                draining = true;
                yieldToNetwork();
            }
        }

        private void drainWindow() {
            long started = System.nanoTime();
            int quota = Math.min(MAX_SENDERS, ready.size());
            // 每个连接本轮最多一个 slice，堆积的连接移至队尾，不能连续抢占。
            while (quota-- > 0) {
                var box = ready.removeFirst();
                try {
                    box.drain();
                } catch (RuntimeException failure) {
                    box.channel.pipeline().fireExceptionCaught(failure);
                }
                if (System.nanoTime() - started >= BUDGET) break;
            }
            if (ready.isEmpty()) draining = false;
            else yieldToNetwork();
        }

        private void yieldToNetwork() {
            try {
                // 同一循环只挂一次续写。零延时定时任务在下一次轮询取出，给读事件和写就绪机会。
                loop.schedule(continuation, 0, TimeUnit.NANOSECONDS);
            } catch (RejectedExecutionException shutdown) {
                draining = false;
                while (!ready.isEmpty()) {
                    var box = ready.removeFirst();
                    box.stop();
                    box.channel.close();
                }
            }
        }
    }

    private volatile Window window;
    private long previousBroadcast;
    /** 一次网络写入中的多个有序独立封包。只交给支持该类型的 083 pipeline。 */
    public static final class Batch {
        private final Frame[] frames;
        private int bytes;
        private int count;

        private Batch(int capacity) { frames = new Frame[capacity]; }
        private void append(Frame packet) {
            frames[count++] = packet;
            bytes += packet.bytes();
        }

        public int bytes() { return bytes; }
        public int count() { return count; }
        public Packet packet(int index) { return frames[index]; }
    }

    private boolean canBatch;
    private final Channel channel;
    private final ArrayDeque<Frame> pending = new ArrayDeque<>();
    private final Runnable sender = this::drain;
    private int bytes, peakPackets, peakBytes;
    private long accepted, written, flushes;
    private boolean scheduled, paused, closing, stopped, overloaded;
    private ScheduledFuture<?> watchdog, closeDeadline;

    public ChannelOutbox(Channel channel) {
        this.channel = channel;
    }

    public boolean offer(Packet packet) {
        Frame frame = Frame.of(packet);
        boolean start = false;
        boolean batch = false;
        synchronized (this) {
            if (closing || stopped || !channel.isActive()) return false;
            if (pending.size() == MAX_PACKETS || frame.bytes() > MAX_BYTES - bytes) {
                overload();
            } else {
                pending.addLast(frame);
                bytes += frame.bytes();
                accepted++;
                peakPackets = Math.max(peakPackets, pending.size());
                peakBytes = Math.max(peakBytes, bytes);
                // 已经排队的连接不需要为每个收件人重复读取时钟。
                if (scheduled || paused) return true;
                if (packet instanceof Frame) {
                    long now = System.nanoTime();
                    batch = previousBroadcast != 0 && now - previousBroadcast < BURST_NANOS;
                    previousBroadcast = now;
                }
                scheduled = true;
                start = true;
            }
        }
        if (start && batch) return submitBroadcast();
        if (start) return submit();
        channel.close();
        return false;
    }

    @Override public void handlerAdded(ChannelHandlerContext ctx) {
        canBatch = ctx.pipeline().get(PacketCodec.class) != null;
        window = WINDOWS.compute(ctx.channel().eventLoop(), (loop, shared) -> {
            if (shared == null) shared = new Window(loop);
            shared.connections++;
            return shared;
        });
    }

    private boolean submitBroadcast() {
        try {
            Window selected = window;
            if (selected == null) return submit();
            selected.add(this);
            return true;
        } catch (RejectedExecutionException rejected) {
            stop();
            channel.close();
            return false;
        }
    }

    private boolean submit() {
        try {
            channel.eventLoop().execute(sender);
            return true;
        } catch (RejectedExecutionException rejected) {
            stop();
            channel.close();
            return false;
        }
    }

    private void drain() {
        int sent = 0;
        int size = 0;
        try {
            while (sent < SLICE && size < SLICE_BYTES && channel.isWritable()) {
                Object message;
                synchronized (this) {
                    if (stopped) return;
                    Frame packet = pending.pollFirst();
                    if (packet == null) break;
                    int limit = Math.min(pending.size() + 1, SLICE - sent);
                    if (canBatch && limit > 1 && size + packet.bytes() < SLICE_BYTES) {
                        Batch batch = new Batch(limit);
                        batch.append(packet);
                        while (batch.count < limit && size + batch.bytes + pending.getFirst().bytes() <= SLICE_BYTES) {
                            batch.append(pending.removeFirst());
                        }
                        bytes -= batch.bytes;
                        size += batch.bytes;
                        sent += batch.count;
                        message = batch;
                    } else {
                        bytes -= packet.bytes();
                        size += packet.bytes();
                        sent++;
                        message = packet;
                    }
                }
                channel.write(message).addListener(ChannelFutureListener.CLOSE_ON_FAILURE);
            }
            if (sent > 0) channel.flush();
            boolean again;
            boolean finishing;
            synchronized (this) {
                written += sent;
                if (sent > 0) flushes++;
                scheduled = false;
                if (stopped) return;
                if (!channel.isWritable()) {
                    pause();
                    return;
                }
                again = !pending.isEmpty();
                finishing = closing;
                if (again) scheduled = true;
                else if (!closing) return;
            }
            if (again) {
                Window selected = window;
                // 关服或换线的末包优先刷完，不再等下一次轮询。
                if (selected == null || finishing) submit();
                else selected.resumeLater(this);
            } else channel.writeAndFlush(Unpooled.EMPTY_BUFFER).addListener(ChannelFutureListener.CLOSE);
        } catch (RuntimeException failure) {
            stop();
            channel.close();
            throw failure;
        }
    }

    private void pause() {
        if (paused || stopped) return;
        paused = true;
        watchdog = channel.eventLoop().schedule(() -> {
            synchronized (this) {
                if (!paused || stopped || channel.isWritable()) return;
                overload();
            }
            channel.close();
        }, STALL_SECONDS, TimeUnit.SECONDS);
    }

    @Override public void channelWritabilityChanged(ChannelHandlerContext ctx) throws Exception {
        boolean wake = false;
        synchronized (this) {
            if (!stopped) {
                if (!channel.isWritable()) pause();
                else {
                    resume();
                    if (!scheduled && (closing || !pending.isEmpty())) {
                        scheduled = true;
                        wake = true;
                    }
                }
            }
        }
        if (wake) submit();
        ctx.fireChannelWritabilityChanged();
    }

    /** 正常切换频道时，最后一包也要写完。即使低于写高水位，最后的 flush 也有独立截止时间。 */
    public void finish() {
        try {
            synchronized (this) {
                if (closing || stopped) return;
                closing = true;
                closeDeadline = channel.eventLoop().schedule(() -> {
                    synchronized (this) {
                        if (stopped) return;
                        overload();
                    }
                    channel.close();
                }, STALL_SECONDS, TimeUnit.SECONDS);
                if (scheduled || paused) return;
                scheduled = true;
            }
            submit();
        } catch (RejectedExecutionException rejected) {
            stop();
            channel.close();
        }
    }

    private void resume() {
        paused = false;
        if (watchdog != null) watchdog.cancel(false);
        watchdog = null;
    }

    private void overload() {
        overloaded = true;
        stop();
    }

    private synchronized void stop() {
        stopped = true;
        scheduled = false;
        resume();
        if (closeDeadline != null) closeDeadline.cancel(false);
        closeDeadline = null;
        pending.clear();
        bytes = 0;
    }

    @Override public void channelInactive(ChannelHandlerContext ctx) {
        stop();
        ctx.fireChannelInactive();
    }

    @Override public void handlerRemoved(ChannelHandlerContext ctx) {
        stop();
        Window selected = window;
        window = null;
        if (selected != null) {
            WINDOWS.computeIfPresent(selected.loop, (loop, current) ->
                    current == selected && --current.connections == 0 ? null : current);
        }
    }

    public synchronized Stats stats() {
        return new Stats(accepted, written, flushes, pending.size(), bytes, peakPackets, peakBytes, overloaded);
    }

    public record Stats(long accepted, long written, long flushes, int queued, int bytes,
                        int peakPackets, int peakBytes, boolean overloaded) {}
}
