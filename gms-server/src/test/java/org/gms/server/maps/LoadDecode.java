package org.gms.server.maps;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.util.ReferenceCountUtil;
import io.netty.util.concurrent.DefaultEventExecutorGroup;
import io.netty.util.concurrent.EventExecutor;
import io.netty.util.concurrent.RejectedExecutionHandlers;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 负载端收包桥。NIO 只交接密文，写入和写回执仍由原 EventLoop 执行。
 * 一个连接只投递到一个有序分片，协议状态、半帧和直方图都只有该线程能修改。
 */
final class LoadDecode extends ChannelInboundHandlerAdapter {
    static final int BLOCK = 16 * 1024;
    static final int LIMIT = 4;
    private static final int MAX_FRAME = 4 + 0xffff;

    @FunctionalInterface
    interface Reader {
        // 同步消耗所有完整帧，未收齐的最后一帧不移动游标。
        void read(ByteBuf input) throws IOException;
    }

    static DefaultEventExecutorGroup workers(int count) {
        if (count < 1 || count > 32) throw new IllegalArgumentException("Invalid decoder count");
        // 最坏情况下 1000 个连接都分给同一个线程。每连接最多 LIMIT 个块及一个关闭通知。
        return new DefaultEventExecutorGroup(count, Thread.ofPlatform().daemon().name("load-decode-", 0).factory(),
                1000 * (LIMIT + 2), RejectedExecutionHandlers.reject());
    }

    private final EventExecutor worker;
    private final Reader reader;
    private final Runnable end;
    private final AtomicReference<Throwable> failure;
    private final AtomicInteger pending = new AtomicInteger();
    private volatile boolean paused;
    // 以下计数均为单写者。进度采样仅作诊断，最终在排空后复核。
    private volatile int peak;
    private volatile long pauses, blocks, decoded, maxWait;
    private ByteBuf partial;

    LoadDecode(EventExecutor worker, Reader reader, Runnable end, AtomicReference<Throwable> failure) {
        this.worker = worker;
        this.reader = reader;
        this.end = end;
        this.failure = failure;
    }

    @Override public void channelRead(ChannelHandlerContext ctx, Object message) {
        if (!(message instanceof ByteBuf block) || block.readableBytes() > BLOCK || paused || failure.get() != null) {
            ReferenceCountUtil.release(message);
            exceptionCaught(ctx, new IOException("Unexpected load read"));
            return;
        }
        int count = pending.incrementAndGet();
        try {
            if (count > LIMIT) throw new IllegalStateException("Decoder backlog exceeded");
            if (count > peak) peak = count;
            if (count == LIMIT) {
                paused = true;
                pauses++;
                ctx.channel().config().setAutoRead(false);
            }
            blocks++;
            long enqueued = System.nanoTime();
            worker.execute(() -> consume(ctx, block, enqueued));
        } catch (Throwable rejected) {
            pending.decrementAndGet();
            block.release();
            exceptionCaught(ctx, rejected);
        }
    }

    private void consume(ChannelHandlerContext ctx, ByteBuf block, long enqueued) {
        try {
            if (failure.get() != null) return;
            maxWait = Math.max(maxWait, System.nanoTime() - enqueued);
            if (partial != null && partial.isReadable()) {
                partial.discardReadBytes().writeBytes(block);
                reader.read(partial);
            } else {
                reader.read(block);
                if (block.isReadable()) {
                    // 不让几字节的半帧长期占用整个池化块。只在遇到拆帧时分配，按连接复用。
                    if (partial == null) partial = Unpooled.buffer(512, MAX_FRAME + BLOCK);
                    partial.clear().writeBytes(block);
                }
            }
            if (partial != null && partial.readableBytes() >= MAX_FRAME) {
                throw new IOException("Undecoded full frame");
            }
            decoded++;
        } catch (Throwable error) {
            exceptionCaught(ctx, error);
        } finally {
            block.release();
            if (pending.decrementAndGet() == 0 && paused && ctx.channel().isActive() && failure.get() == null) {
                try {
                    ctx.executor().execute(() -> {
                        // 旧一轮排空的通知可能赶上新一轮暂停。只允许当前空队列恢复读取。
                        if (paused && pending.get() == 0 && ctx.channel().isActive() && failure.get() == null) {
                            paused = false;
                            ctx.channel().config().setAutoRead(true);
                        }
                    });
                } catch (Throwable rejected) {
                    exceptionCaught(ctx, rejected);
                }
            }
        }
    }

    @Override public void channelInactive(ChannelHandlerContext ctx) {
        try {
            // 同一分片先处理已交接的最后一块，不能把尚在排队的数据判作短读。
            worker.execute(() -> {
                try {
                    if (partial != null && partial.isReadable()) throw new IOException("Truncated load frame");
                    end.run();
                } catch (Throwable error) {
                    failure.compareAndSet(null, error);
                } finally {
                    release();
                }
            });
        } catch (Throwable rejected) {
            failure.compareAndSet(null, rejected);
        }
        ctx.fireChannelInactive();
    }

    // 只由该分片的关闭通知，或全部线程已退出后的清理路径调用。
    void release() {
        if (partial != null) {
            partial.release();
            partial = null;
        }
    }

    @Override public void exceptionCaught(ChannelHandlerContext ctx, Throwable error) {
        failure.compareAndSet(null, error);
        ctx.close();
    }

    int pending() { return pending.get(); }
    int peak() { return peak; }
    long pauses() { return pauses; }
    long blocks() { return blocks; }
    long decoded() { return decoded; }
    long maxWait() { return maxWait; }
}
