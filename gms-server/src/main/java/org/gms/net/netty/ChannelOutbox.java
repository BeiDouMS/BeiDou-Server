package org.gms.net.netty;

import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.util.concurrent.ScheduledFuture;
import org.gms.net.packet.ByteBufOutPacket;
import org.gms.net.packet.Packet;

import java.util.ArrayDeque;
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
                if (scheduled || paused) return true;
                scheduled = true;
                start = true;
            }
        }
        if (start) return submit();
        channel.close();
        return false;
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
                Frame packet;
                synchronized (this) {
                    if (stopped) return;
                    packet = pending.pollFirst();
                    if (packet == null) break;
                    bytes -= packet.bytes();
                }
                channel.write(packet).addListener(ChannelFutureListener.CLOSE_ON_FAILURE);
                size += packet.bytes();
                sent++;
            }
            if (sent > 0) channel.flush();
            boolean again;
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
                if (again) scheduled = true;
                else if (!closing) return;
            }
            if (again) submit();
            else channel.writeAndFlush(Unpooled.EMPTY_BUFFER).addListener(ChannelFutureListener.CLOSE);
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
    }

    public synchronized Stats stats() {
        return new Stats(accepted, written, flushes, pending.size(), bytes, peakPackets, peakBytes, overloaded);
    }

    public record Stats(long accepted, long written, long flushes, int queued, int bytes,
                        int peakPackets, int peakBytes, boolean overloaded) {}
}
