package org.gms.net.netty;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.util.ReferenceCountUtil;
import io.netty.util.concurrent.ScheduledFuture;
import org.gms.net.opcodes.RecvOpcode;
import org.gms.net.packet.InPacket;

import java.util.ArrayDeque;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.LongConsumer;
import java.util.function.Supplier;

/**
 * 一个已接入的连接仅有一个业务消费者。事件循环负责协议、入队和读水位，
 * 虚拟线程按到达顺序调用业务对象。不得用 ctx.fireChannelRead 将业务重新投递给 I/O 线程。
 * 拒绝、断线或超时后禁止再执行排队动作，正在执行的事务自行收尾，再执行一次离线清理。
 */
public final class ChannelIngress extends ChannelInboundHandlerAdapter {
    static final int MAX_PACKETS = 256;
    static final int MAX_BYTES = 512 * 1024;
    static final int HIGH_PACKETS = 64;
    static final int HIGH_BYTES = 128 * 1024;
    static final int LOW_PACKETS = 16;
    static final int LOW_BYTES = 32 * 1024;
    private static final long STALL_NANOS = TimeUnit.SECONDS.toNanos(45);
    // 排队与校验共用预算；登录查库、认领、选角等仍使用普通单包超时。
    public static final long LOGIN_VERIFICATION_NANOS = TimeUnit.SECONDS.toNanos(210);

    // 包括尚未完成准入和断线善后的连接。全局预算覆盖在途包，防止跨连接堆积。
    private static final Semaphore SESSIONS = new Semaphore(8192);
    private static final Semaphore PACKETS = new Semaphore(65536);
    private static final Semaphore BYTES = new Semaphore(64 * 1024 * 1024);

    @FunctionalInterface
    interface Installer {
        void install(ChannelHandlerContext context, ChannelInboundHandlerAdapter client, ChannelIngress ingress);
    }

    private record Entry(Object message, int size, long arrival, boolean packet) {}

    private final Supplier<? extends ChannelInboundHandlerAdapter> admission;
    private final Installer installer;
    private final LongConsumer waitNanos;
    private final long stallNanos;
    private final Semaphore ready = new Semaphore(0);
    private final CompletableFuture<Boolean> installed = new CompletableFuture<>();
    private final ArrayDeque<Entry> pending = new ArrayDeque<>();
    private ScheduledFuture<?> watchdog;
    private volatile Thread consumer;
    private ChannelSessions sessions;
    private volatile long started;
    private InPacket dispatching;
    private int dispatchPosition;
    private boolean verificationUsed;
    private FutureTask<Boolean> verification;
    private long verificationStart;
    private int queued, bytes, peakPackets, peakBytes;
    private long accepted, processed, rejected, pauses, maxWaitNanos;
    private final PacketRate rate = new PacketRate(System.nanoTime());
    private boolean active, paused, resumePending, closing, ended, overloaded, stopped;
    private Throwable failure;

    /** 已装好协议的管道复用此入口。target 仅作为业务对象，不再单独装入 pipeline。 */
    public ChannelIngress(ChannelInboundHandlerAdapter target) {
        this(target, ignored -> {});
    }

    public ChannelIngress(ChannelInboundHandlerAdapter target, LongConsumer waitNanos) {
        this(() -> Objects.requireNonNull(target), null, waitNanos, STALL_NANOS);
    }

    ChannelIngress(Supplier<? extends ChannelInboundHandlerAdapter> admission, Installer installer) {
        this(admission, installer, ignored -> {}, STALL_NANOS);
    }

    ChannelIngress(Supplier<? extends ChannelInboundHandlerAdapter> admission, Installer installer,
                   LongConsumer waitNanos, long stallNanos) {
        this.admission = Objects.requireNonNull(admission);
        this.installer = installer;
        this.waitNanos = Objects.requireNonNull(waitNanos);
        this.stallNanos = stallNanos;
    }

    /** 只允许在加入 Netty 管道之前绑定该频道。 */
    ChannelIngress trackedBy(ChannelSessions sessions) {
        if (active) throw new IllegalStateException();
        this.sessions = sessions;
        return this;
    }

    boolean isConsumer() {
        return Thread.currentThread() == consumer;
    }

    // 仅供已关闭的内存通道收尾。正常网络连接仍由 ChannelSessions 异步跟踪。
    void awaitStopped(long millis) throws InterruptedException {
        Thread owner = consumer;
        if (millis <= 0 || owner == Thread.currentThread()) throw new IllegalArgumentException();
        if (owner != null) owner.join(millis);
        if (consumer != null || !stats().stopped()) throw new IllegalStateException();
    }

    public boolean shuttingDown() {
        return sessions != null && sessions.closing();
    }

    @Override public void handlerAdded(ChannelHandlerContext ctx) {
        // 独立压测或嵌入式通道可能已经触发 active，后加的业务入口也必须启动。
        if (installer == null && ctx.channel().isRegistered() && ctx.channel().isActive()) channelActive(ctx);
    }

    @Override public void channelActive(ChannelHandlerContext ctx) {
        if (active) return;
        active = true;
        started = System.nanoTime();
        if (sessions != null && !sessions.register(this, ctx.channel())) {
            unavailable(ctx);
            return;
        }
        if (!SESSIONS.tryAcquire()) {
            unavailable(ctx);
            return;
        }
        try {
            watchdog = ctx.executor().scheduleWithFixedDelay(() -> {
                if (stalled()) reject(ctx);
            }, stallNanos, stallNanos, TimeUnit.NANOSECONDS);
            consumer = Thread.ofVirtual().name("083-ingress-" + ctx.channel().id().asShortText())
                    .inheritInheritableThreadLocals(false).unstarted(() -> consume(ctx));
            // 不带入其他会话的线程变量，保留 Spring Boot 可执行 JAR 的应用类加载器。
            consumer.setContextClassLoader(Thread.currentThread().getContextClassLoader());
            consumer.start();
        } catch (RuntimeException | Error unavailable) {
            SESSIONS.release();
            unavailable(ctx);
            if (unavailable instanceof Error fatal) throw fatal;
        }
    }

    private void unavailable(ChannelHandlerContext ctx) {
        if (sessions != null) sessions.finished(this);
        synchronized (this) {
            stopped = true;
        }
        reject(ctx);
    }

    private void consume(ChannelHandlerContext ctx) {
        ChannelInboundHandlerAdapter target = null;
        try {
            if (installer != null && (installed.isDone() || shuttingDown())) return;
            target = admission.get();
            if (target == null || !install(ctx, target)) {
                ctx.channel().close();
                return;
            }
            target.channelActive(ctx);
            started = 0;
            for (;;) {
                ready.acquireUninterruptibly();
                Entry entry;
                synchronized (this) {
                    if (ended) break;
                    entry = pending.pollFirst();
                }
                if (entry == null) continue;
                started = System.nanoTime();
                try {
                    if (entry.packet) {
                        dispatching = (InPacket) entry.message;
                        dispatchPosition = dispatching.getPosition();
                        verificationUsed = false;
                        long wait = Math.max(1, started - entry.arrival);
                        synchronized (this) {
                            maxWaitNanos = Math.max(wait, maxWaitNanos);
                        }
                        waitNanos.accept(wait);
                        target.channelRead(ctx, entry.message);
                    } else {
                        target.userEventTriggered(ctx, entry.message);
                    }
                } finally {
                    dispatching = null;
                    started = 0;
                    release(entry, true);
                    resumeIfReady(ctx);
                }
            }
        } catch (Throwable broken) {
            end(broken);
            ctx.channel().close();
        } finally {
            started = 0;
            end(null);
            try {
                if (target != null) offline(ctx, target);
            } finally {
                synchronized (this) {
                    stopped = true;
                }
                SESSIONS.release();
                consumer = null;
                if (sessions != null) sessions.finished(this);
            }
        }
    }

    /** 仅当前登录封包的业务消费者能申请一次。协议位置必须还原，不读取口令内容。 */
    public synchronized boolean beginLoginVerification(FutureTask<Boolean> job) {
        if (!isConsumer() || dispatching == null || verificationUsed || closing || shuttingDown()
                || started == 0 || verification != null || job == null || job.isDone()) return false;
        int position = dispatching.getPosition();
        if (position - dispatchPosition < Short.BYTES) return false;
        try {
            dispatching.seek(dispatchPosition);
            if (dispatching.readShort() != RecvOpcode.LOGIN_PASSWORD.getValue()) return false;
        } finally {
            dispatching.seek(position);
        }
        long now = System.nanoTime();
        if (now - started >= stallNanos) return false;
        verificationUsed = true;
        verificationStart = now;
        verification = job;
        return true;
    }

    /** 仅扣除实际用在认证上的时间。此前的登录查库耗时仍计入本封包，不能重置普通超时。 */
    public synchronized boolean finishLoginVerification(FutureTask<Boolean> job) {
        if (!isConsumer() || job == null || verification != job) return false;
        long elapsed = System.nanoTime() - verificationStart;
        started += Math.min(elapsed, LOGIN_VERIFICATION_NANOS);
        verification = null;
        return !closing && !shuttingDown() && elapsed < LOGIN_VERIFICATION_NANOS && !job.isCancelled();
    }

    private synchronized boolean stalled() {
        long since = started;
        if (since == 0) return false;
        long now = System.nanoTime();
        long elapsed = now - since;
        if (verification != null) elapsed -= Math.min(now - verificationStart, LOGIN_VERIFICATION_NANOS);
        return elapsed >= stallNanos;
    }

    private boolean install(ChannelHandlerContext ctx, ChannelInboundHandlerAdapter target) {
        if (installer == null) return true;
        // 准入可能执行数据库操作。只有握手、管道和开读回到所属事件循环。
        ctx.executor().execute(() -> {
            try {
                if (installed.isDone() || !ctx.channel().isActive() || ctx.isRemoved()) {
                    installed.complete(false);
                    return;
                }
                installer.install(ctx, target, this);
                ctx.channel().config().setAutoRead(true);
                installed.complete(true);
            } catch (Throwable broken) {
                installed.completeExceptionally(broken);
            }
        });
        return installed.join();
    }

    private void offline(ChannelHandlerContext ctx, ChannelInboundHandlerAdapter target) {
        try {
            Throwable cause;
            synchronized (this) {
                cause = failure;
            }
            try {
                if (cause != null) target.exceptionCaught(ctx, cause);
            } finally {
                target.channelInactive(ctx);
            }
        } catch (Throwable broken) {
            ctx.fireExceptionCaught(broken);
        }
    }

    @Override public void channelRead(ChannelHandlerContext ctx, Object message) {
        if (message instanceof InPacket packet) {
            offer(ctx, message, packet.available(), true);
        } else {
            ReferenceCountUtil.safeRelease(message);
            reject(ctx);
        }
    }

    @Override public void userEventTriggered(ChannelHandlerContext ctx, Object event) {
        offer(ctx, event, 0, false);
    }

    private void offer(ChannelHandlerContext ctx, Object message, int size, boolean packet) {
        long now = System.nanoTime();
        boolean acceptedHere = false;
        boolean pause = false;
        boolean fail = false;
        synchronized (this) {
            if (active && !closing) {
                if (queued < MAX_PACKETS && size >= 0 && size <= MAX_BYTES - bytes && rate.allow(now)
                        && PACKETS.tryAcquire()) {
                    if (BYTES.tryAcquire(size)) {
                        pending.addLast(new Entry(message, size, now, packet));
                        if (packet) accepted++;
                        bytes += size;
                        queued++;
                        peakBytes = Math.max(peakBytes, bytes);
                        peakPackets = Math.max(peakPackets, queued);
                        acceptedHere = true;
                        if (!paused && (queued >= HIGH_PACKETS || bytes >= HIGH_BYTES)) {
                            paused = pause = true;
                            pauses++;
                        }
                    } else PACKETS.release();
                }
                fail = !acceptedHere;
            }
            if (!acceptedHere && packet) rejected++;
        }
        if (acceptedHere) {
            if (pause) ctx.channel().config().setAutoRead(false);
            ready.release();
        } else {
            ReferenceCountUtil.safeRelease(message);
            if (fail) reject(ctx);
        }
    }

    /** 事件循环上的独立令牌桶。即使业务完全跟得上，也不能让单连接长期占满处理能力。 */
    static final class PacketRate {
        static final int BURST = 512;
        static final long TOKEN_NANOS = TimeUnit.SECONDS.toNanos(1) / 256;
        private long refill;
        private int tokens = BURST;

        PacketRate(long start) {
            refill = start;
        }

        boolean allow(long now) {
            long earned = (now - refill) / TOKEN_NANOS;
            if (earned > 0) {
                tokens = (int) Math.min(BURST, tokens + earned);
                refill += earned * TOKEN_NANOS;
            }
            if (tokens == 0) return false;
            tokens--;
            return true;
        }
    }

    private void resumeIfReady(ChannelHandlerContext ctx) {
        synchronized (this) {
            if (closing || !paused || resumePending || queued > LOW_PACKETS || bytes > LOW_BYTES) return;
            resumePending = true;
        }
        try {
            ctx.executor().execute(() -> {
                synchronized (this) {
                    resumePending = false;
                    if (closing || queued > LOW_PACKETS || bytes > LOW_BYTES || !ctx.channel().isActive()) return;
                    paused = false;
                }
                ctx.channel().config().setAutoRead(true);
            });
        } catch (RejectedExecutionException rejected) {
            end(rejected);
            ctx.channel().close();
        }
    }

    private void release(Entry entry, boolean dispatched) {
        // 083 解码器交付独立堆数组封装的 InPacket，无共享解码缓冲区。
        // 引用计数消息由本处理器拥有；业务只在同步回调期间借用，拒绝和撤销也必须释放。
        ReferenceCountUtil.safeRelease(entry.message);
        BYTES.release(entry.size);
        PACKETS.release();
        synchronized (this) {
            bytes -= entry.size;
            queued--;
            if (entry.packet) {
                if (dispatched) processed++;
                else rejected++;
            }
        }
    }

    /** 切线或正常退出时先停止接收业务，出站队列仍可把最后一个封包刷完。 */
    public void stopAccepting() {
        ArrayDeque<Entry> discarded;
        FutureTask<Boolean> cancel;
        synchronized (this) {
            if (closing) return;
            closing = true;
            cancel = verification;
            discarded = new ArrayDeque<>(pending);
            pending.clear();
        }
        // 取消后唤醒等待者，由它从执行器队列中移除任务；已开始的纯校验不涉及数据库或会话。
        if (cancel != null) cancel.cancel(false);
        for (Entry entry : discarded) release(entry, false);
    }

    /** 先 stopAccepting，再判定下线是否需要等待已经开始的业务返回。 */
    public synchronized boolean hasInFlight() {
        return queued != 0 || started != 0;
    }

    private void reject(ChannelHandlerContext ctx) {
        synchronized (this) {
            overloaded = true;
        }
        end(null);
        ctx.channel().close();
    }

    private void end(Throwable cause) {
        stopAccepting();
        synchronized (this) {
            if (ended) return;
            ended = true;
            if (!active) stopped = true;
            failure = cause;
        }
        if (watchdog != null) watchdog.cancel(false);
        installed.complete(false);
        ready.release();
    }

    @Override public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        end(cause);
        ctx.channel().close();
    }

    @Override public void channelInactive(ChannelHandlerContext ctx) {
        end(null);
    }

    @Override public void handlerRemoved(ChannelHandlerContext ctx) {
        end(null);
        if (ctx.channel().isActive()) ctx.channel().close();
    }

    public synchronized Stats stats() {
        return new Stats(queued, bytes, peakPackets, peakBytes, accepted, processed, rejected, pauses,
                maxWaitNanos, overloaded, stopped);
    }

    public record Stats(int queued, int bytes, int peakPackets, int peakBytes, long accepted,
                        long processed, long rejected, long pauses, long maxWaitNanos,
                        boolean overloaded, boolean stopped) {}
}
