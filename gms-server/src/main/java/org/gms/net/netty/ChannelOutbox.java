package org.gms.net.netty;

import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.EventLoop;
import io.netty.util.concurrent.ScheduledFuture;
import org.gms.net.encryption.PacketCodec;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.ByteBufOutPacket;
import org.gms.net.packet.Packet;

import java.util.ArrayDeque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * 单个频道连接的有界 FIFO。发布端只入队，事件循环负责写、刷和恢复。
 * 所有封包必须依次通过各自连接的编码器，不能丢弃中间的状态包或移动片段。
 */
public final class ChannelOutbox extends ChannelInboundHandlerAdapter {
    static final int MAX_PACKETS = 8192;
    static final int MAX_BYTES = 1024 * 1024;
    static final int SLICE = 128;
    private static final int BACKLOG_PACKETS = 1024;
    private static final int BACKLOG_SLICE = 2 * SLICE;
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

        private boolean playerSpawn() {
            return content.length >= 6 && ((content[0] & 255) | (content[1] & 255) << 8)
                    == SendOpcode.SPAWN_PLAYER.getValue();
        }
    }

    // 首次广播直接进入轮转，只有连续广播才等合并窗口。积累到四分之一批即可提前排队。
    static final int EARLY_PACKETS = SLICE / 4;
    static final int EARLY_BYTES = SLICE_BYTES / 4;
    private static final long BURST_NANOS = TimeUnit.MILLISECONDS.toNanos(20);
    private static final int WINDOW_MS = 6;
    private static final ConcurrentHashMap<EventLoop, Window> WINDOWS = new ConcurrentHashMap<>();

    /**
     * 当前仍有连接的各事件循环的累计量。windows 包括提前唤醒所有连接后到期的空窗，
     * denseWindows 是其中按 14ms 调度的次数。lateWindows 指超过预约时刻至少 1ms。
     * maxWaitNanos 是广播首次排期至开始处理的等待，不含已暂停连接的不可写时长和续写。
     * 仅在诊断采样时合并，分循环读取，不持有连接锁。最后一个连接移除时该循环的数据随之释放。
     */
    public record WindowStats(long windows, long denseWindows, long expiredSenders, long lateWindows,
                              long maxLateNanos, int maxBatch, int maxReady, long recoverySlices,
                              long maxWaitNanos) {}

    public static WindowStats windowStats() {
        long windows = 0, dense = 0, expired = 0, late = 0, maxLate = 0, slices = 0, maxWait = 0;
        int batch = 0, ready = 0;
        for (Window window : WINDOWS.values()) {
            WindowStats stats = window.snapshot();
            windows += stats.windows();
            dense += stats.denseWindows();
            expired += stats.expiredSenders();
            late += stats.lateWindows();
            maxLate = Math.max(maxLate, stats.maxLateNanos());
            batch = Math.max(batch, stats.maxBatch());
            ready = Math.max(ready, stats.maxReady());
            slices += stats.recoverySlices();
            maxWait = Math.max(maxWait, stats.maxWaitNanos());
        }
        return new WindowStats(windows, dense, expired, late, maxLate, batch, ready, slices, maxWait);
    }

    static final class Window implements Runnable {
        // 限制一次唤醒占用的连接数和耗时，避免同循环的读事件、心跳和关闭回调整窗等待。
        static final int MAX_SENDERS = 16;
        private static final long BUDGET = TimeUnit.MICROSECONDS.toNanos(500);
        private final EventLoop loop;
        private int connections;
        // 上一轮实际到期的发送者足够多，才在短期内合并更多连续广播。
        // 不按在线人数猜测活跃度。个人响应和到达提前发送阈值的连接仍立即唤醒。
        static final int DENSE_SENDERS = 64;
        static final int DENSE_MS = 14;
        // 忽略普通的亚毫秒抖动。调度或整批轮转已挤占合并时间时才收回 3ms。
        private static final int RECOVERY_MS = 11;
        private static final long SLOW_TIMER = TimeUnit.MILLISECONDS.toNanos(2);
        private static final long RECOVERY_HORIZON = TimeUnit.MILLISECONDS.toNanos(DENSE_MS);
        private static final long RECENT = TimeUnit.MILLISECONDS.toNanos(60);
        private int expiredSenders;
        private long lastExpiry, deadline, lastLate;
        private volatile long lastSlowTurn;
        private boolean dense;
        private long windows, denseWindows, totalExpired, lateWindows, maxLateNanos;
        private int maxBatch;
        // 事件循环是唯一写入方。仅在峰值刷新或实际拆分积压切片时发布。
        private volatile int maxReady;
        private volatile long recoverySlices, maxWaitNanos;
        private final LongSupplier clock;
        // 延后集合与连接一一对应。提前唤醒摘一个节点，到期摘整条链，都只在锁内做 O(1) 操作。
        private ChannelOutbox first, last;
        private int deferredCount, rotation;
        private long generation;
        private boolean timerArmed;
        private ArrayDeque<ChannelOutbox> immediate = new ArrayDeque<>();
        private final Runnable wake = () -> dispatch(false);
        private final Runnable continuation = this::continueWindow;
        // draining 只由事件循环在窗口锁内修改。发布线程在同一把锁下判定是否需要唤醒。
        private boolean draining;
        // 只在本 EventLoop 使用。所有到期窗口和超出单连接额度的续写共用一条轮转队列。
        private ArrayDeque<ChannelOutbox> ready = new ArrayDeque<>();

        Window(EventLoop loop) {
            this(loop, System::nanoTime);
        }

        Window(EventLoop loop, LongSupplier clock) {
            this.loop = loop;
            this.clock = clock;
        }

        synchronized WindowStats snapshot() {
            return new WindowStats(windows, denseWindows, totalExpired, lateWindows, maxLateNanos,
                    maxBatch, maxReady, recoverySlices, maxWaitNanos);
        }

        // 个人回包若先于广播线程到达，已撤销 deferred，迟到的广播直接走即时队列。
        synchronized void enqueue(ChannelOutbox sender) {
            if (sender.window != this) return;
            if (sender.deferred) add(sender);
            else enqueueNow(sender);
        }

        synchronized void add(ChannelOutbox sender) {
            if (sender.waitingGeneration == generation && (sender == first || sender.waitingPrev != null)) return;
            if (!timerArmed) {
                long now = clock.getAsLong();
                int delay = WINDOW_MS;
                if (expiredSenders >= DENSE_SENDERS && now - lastExpiry < RECENT
                        && lastLate < TimeUnit.MILLISECONDS.toNanos(WINDOW_MS)) {
                    // 定时器准点不代表最后一个连接也准点。仅响应最近一次长窗内的实际积压，
                    // 既不重设进行中的定时器，也不因历史峰值永久增加刷新次数。
                    long slow = lastSlowTurn;
                    delay = lastLate >= SLOW_TIMER || slow != 0 && now - slow < RECOVERY_HORIZON
                            ? RECOVERY_MS : DENSE_MS;
                }
                dense = delay == DENSE_MS;
                deadline = now + TimeUnit.MILLISECONDS.toNanos(delay);
                loop.schedule(this, delay, TimeUnit.MILLISECONDS);
                timerArmed = true;
            }
            sender.waitingGeneration = generation;
            sender.waitingPrev = last;
            if (last == null) first = sender;
            else last.waitingNext = sender;
            last = sender;
            deferredCount++;
        }

        private boolean unlink(ChannelOutbox sender) {
            // 到期后由事件循环独占旧链。迟到的 promote/detach 不得读写旧链上的任何链接。
            if (sender.waitingGeneration != generation) return false;
            ChannelOutbox prev = sender.waitingPrev;
            if (prev == null && first != sender) return false;
            ChannelOutbox next = sender.waitingNext;
            if (prev == null) first = next;
            else prev.waitingNext = next;
            if (next == null) last = prev;
            else next.waitingPrev = prev;
            sender.waitingPrev = sender.waitingNext = null;
            deferredCount--;
            return true;
        }

        // 只由事件循环处理本次摘下的链，不能越过已经就绪的连接。轮换起点时从较近的一侧定位。
        private void appendExpired(ChannelOutbox head, ChannelOutbox tail, int count, int offset) {
            if (offset != 0) {
                ChannelOutbox start;
                if (offset <= count / 2) {
                    start = head;
                    for (int i = 0; i < offset; i++) start = start.waitingNext;
                } else {
                    start = tail;
                    for (int i = count - 1; i > offset; i--) start = start.waitingPrev;
                }
                tail.waitingNext = head;
                start.waitingPrev.waitingNext = null;
                head = start;
            }
            while (head != null) {
                var sender = head;
                head = sender.waitingNext;
                sender.waitingPrev = sender.waitingNext = null;
                sender.deferred = false;
                ready.addLast(sender);
            }
        }

        private void enqueueNow(ChannelOutbox sender) {
            if (!draining && immediate.isEmpty()) loop.execute(wake);
            immediate.addLast(sender);
        }

        synchronized void promote(ChannelOutbox sender) {
            // 上一个窗口的唤醒可能晚于下一轮入队，不能抢走新窗口的发送机会。
            if (!sender.deferred && unlink(sender)) enqueueNow(sender);
        }

        synchronized void detach(ChannelOutbox sender) {
            unlink(sender);
        }

        // 调用者持有窗口锁且处于事件循环。锁内绝不进入单连接 drain/stop。
        private void takeImmediate() {
            if (immediate.isEmpty()) return;
            if (ready.isEmpty()) {
                // 一轮大量同时唤醒时交换空队列，避免在窗口锁内逐条复制连接。
                var empty = ready;
                ready = immediate;
                immediate = empty;
                return;
            }
            ChannelOutbox sender;
            while ((sender = immediate.pollFirst()) != null) ready.addLast(sender);
        }

        @Override public void run() {
            dispatch(true);
        }

        private void dispatch(boolean expired) {
            ChannelOutbox head = null, tail = null;
            int offset = 0;
            boolean start;
            synchronized (this) {
                // 定时器可能比已投递的即时唤醒先执行。先接住已提速的个人回包与首包。
                takeImmediate();
                if (expired) {
                    timerArmed = false;
                    head = first;
                    tail = last;
                    first = last = null;
                    generation++;
                    expiredSenders = deferredCount;
                    deferredCount = 0;
                    if (expiredSenders >= DENSE_SENDERS) {
                        offset = rotation % expiredSenders;
                        rotation = (offset + MAX_SENDERS) % expiredSenders;
                    } else rotation = 0;
                    lastExpiry = clock.getAsLong();
                    lastLate = Math.max(0, lastExpiry - deadline);
                    windows++;
                    if (dense) denseWindows++;
                    if (lastLate >= TimeUnit.MILLISECONDS.toNanos(1)) lateWindows++;
                    maxLateNanos = Math.max(maxLateNanos, lastLate);
                    totalExpired += expiredSenders;
                    maxBatch = Math.max(maxBatch, expiredSenders);
                }
                // 在释放锁前接管唤醒责任，交接期间到达的即时请求由本轮或已挂起的续写接住。
                start = !draining && (head != null || !ready.isEmpty());
                if (start) draining = true;
            }
            if (head != null) appendExpired(head, tail, expiredSenders, offset);
            if (start) drainWindow();
        }

        // 只在本事件循环内调用。已排队但尚未执行的首次唤醒不能代替续写的网络轮询。
        void resumeLater(ChannelOutbox sender) {
            ready.addLast(sender);
            if (draining) return;
            synchronized (this) {
                draining = true;
            }
            yieldToNetwork();
        }

        private void continueWindow() {
            synchronized (this) {
                takeImmediate();
            }
            drainWindow();
        }

        private void drainWindow() {
            long started = clock.getAsLong();
            long now = started;
            int waiting = ready.size();
            if (waiting > maxReady) maxReady = waiting;
            int quota = Math.min(MAX_SENDERS, waiting);
            // 每个连接本轮最多一个 slice，堆积的连接移至队尾，不能连续抢占。
            while (quota-- > 0) {
                var box = ready.removeFirst();
                try {
                    if (box.waitingSince != 0) {
                        // 复用轮转预算的时间戳，不为每个包增设计时器。
                        long waited = now - box.waitingSince;
                        box.waitingSince = 0;
                        if (waited > maxWaitNanos) maxWaitNanos = waited;
                        if (waited >= BURST_NANOS && lastSlowTurn != now) lastSlowTurn = now;
                    }
                    box.drain(ready.size() >= MAX_SENDERS - 1 ? this : null);
                } catch (RuntimeException failure) {
                    box.channel.pipeline().fireExceptionCaught(failure);
                }
                now = clock.getAsLong();
                if (now - started >= BUDGET) break;
            }
            if (ready.isEmpty()) {
                // 与发布线程互斥：本轮最后一次写入期间新增的请求也必须有后继任务。
                synchronized (this) {
                    if (immediate.isEmpty()) {
                        draining = false;
                        return;
                    }
                }
            }
            yieldToNetwork();
        }

        private void yieldToNetwork() {
            try {
                // 同一循环只挂一次续写。零延时定时任务在下一次轮询取出，给读事件和写就绪机会。
                loop.schedule(continuation, 0, TimeUnit.NANOSECONDS);
            } catch (RejectedExecutionException shutdown) {
                synchronized (this) {
                    takeImmediate();
                    draining = false;
                }
                while (!ready.isEmpty()) {
                    var box = ready.removeFirst();
                    box.stop();
                    box.channel.close();
                }
            }
        }
    }

    // 当前代由 Window 在锁内读写。整链到期后，仅事件循环可访问其链接，直至入 ready。
    private ChannelOutbox waitingPrev, waitingNext;
    private long waitingGeneration;
    private volatile Window window;
    private final LongSupplier clock;
    private volatile boolean deferred;
    // 首次排期写入后经 Window.enqueue 发布，事件循环仅计一次等待，续写不重复计时。
    private long previousBroadcast, previousSpawn, waitingSince;
    private boolean privatePending;
    /** 一次网络写入中的多个有序独立封包。只交给支持该类型的 083 pipeline。 */
    public static final class Batch {
        private final Frame[] frames;
        private int bytes;
        private int count;

        private Batch(int capacity) { frames = new Frame[capacity]; }
        // 整批落入本轮额度时直接复制环形队列的引用，沿用在入队时核过的字节数。
        // 仍由编码器逐帧处理，每次写入的数组只属于该批次。
        private Batch(ArrayDeque<Frame> source, int totalBytes) {
            count = source.size();
            frames = source.toArray(new Frame[count]);
            bytes = totalBytes;
        }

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
        this(channel, System::nanoTime);
    }

    ChannelOutbox(Channel channel, LongSupplier clock) {
        this.channel = channel;
        this.clock = clock;
    }

    public boolean offer(Packet packet) {
        Frame frame = Frame.of(packet);
        boolean start = false;
        boolean promote = false;
        Window broadcasts = null;
        synchronized (this) {
            if (closing || stopped || !channel.isActive()) return false;
            if (pending.size() == MAX_PACKETS || frame.bytes() > MAX_BYTES - bytes) {
                overload();
            } else {
                pending.addLast(frame);
                // 进图时同一接收者短时间看到大量角色。只合并调度，内容仍逐人构建、逐帧编码。
                // SET_FIELD、宠物外观及其他私包仍立即提速，不能越过已入队的出场包。
                boolean spawn = canBatch && packet.getClass() == ByteBufOutPacket.class && frame.playerSpawn();
                boolean merge = spawn || packet instanceof Frame;
                if (!merge) privatePending = true;
                bytes += frame.bytes();
                accepted++;
                peakPackets = Math.max(peakPackets, pending.size());
                peakBytes = Math.max(peakBytes, bytes);
                if (paused) return true;
                if (scheduled) {
                    // 私人回包必须排在本连接已有消息之后，但无需等合并窗口耗尽。
                    if (!deferred || merge && pending.size() < EARLY_PACKETS && bytes < EARLY_BYTES) {
                        return true;
                    }
                    deferred = false;
                    promote = true;
                    broadcasts = window;
                } else {
                    scheduled = true;
                    start = true;
                    if (merge && window != null) {
                        long now = clock.getAsLong();
                        long previous = spawn ? previousSpawn : previousBroadcast;
                        deferred = previous != 0 && now - previous < BURST_NANOS && bytes < EARLY_BYTES;
                        if (spawn) previousSpawn = now;
                        else previousBroadcast = now;
                        waitingSince = now;
                        broadcasts = window;
                    }
                }
            }
        }
        // 不在连接锁内调度，也不让地图发布线程等待任何网络写入。
        if (broadcasts != null) {
            try {
                if (promote) broadcasts.promote(this);
                else broadcasts.enqueue(this);
                return true;
            } catch (RejectedExecutionException rejected) {
                stop();
                channel.close();
                return false;
            }
        }
        if (start) return submit();
        channel.close();
        return false;
    }

    @Override public void handlerAdded(ChannelHandlerContext ctx) {
        canBatch = ctx.pipeline().get(PacketCodec.class) != null;
        window = WINDOWS.compute(ctx.channel().eventLoop(), (loop, shared) -> {
            if (shared == null) shared = new Window(loop, clock);
            shared.connections++;
            return shared;
        });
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
        drain(null);
    }

    private void drain(Window crowded) {
        int packetLimit = SLICE;
        int sent = 0;
        int size = 0;
        try {
            while (sent < packetLimit && size < SLICE_BYTES && channel.isWritable()) {
                Object message;
                synchronized (this) {
                    if (stopped) return;
                    // 只有支持整批编码且已严重积压的连接才合并两片，减少重复轮转和刷新。
                    // 仍按同一 FIFO、字节预算及可写状态发送，每次轮转重新判断积压。
                    if (sent == 0 && canBatch && !closing && pending.size() >= BACKLOG_PACKETS) {
                        packetLimit = BACKLOG_SLICE;
                    } else if (sent == 0 && crowded != null && !closing && !privatePending
                            && pending.size() > SLICE && bytes <= SLICE_BYTES) {
                        // 仅当整段积压不受字节上限切分时，才能按帧数将末轮余量挪至首轮，
                        // 保证已有积压不增加刷新次数。个人回包与关服不缩减额度。
                        int remainder = pending.size() % SLICE;
                        if (remainder > 0 && remainder <= SLICE / 2) {
                            packetLimit = SLICE / 2;
                            crowded.recoverySlices++;
                        }
                    }
                    Frame packet = pending.peekFirst();
                    // 首帧允许单独写出，后续帧必须留在本轮 64 KiB 预算内。
                    if (packet == null || sent != 0 && size + packet.bytes() > SLICE_BYTES) break;
                    int limit = Math.min(pending.size(), packetLimit - sent);
                    if (canBatch && limit > 1 && size + packet.bytes() < SLICE_BYTES) {
                        Batch batch;
                        if (limit == pending.size() && size + bytes <= SLICE_BYTES) {
                            batch = new Batch(pending, bytes);
                            pending.clear();
                        } else {
                            batch = new Batch(limit);
                            while (batch.count < limit && size + batch.bytes + pending.getFirst().bytes() <= SLICE_BYTES) {
                                batch.append(pending.removeFirst());
                            }
                        }
                        bytes -= batch.bytes;
                        size += batch.bytes;
                        sent += batch.count;
                        message = batch;
                    } else {
                        pending.removeFirst();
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
                deferred = false;
                if (pending.isEmpty()) privatePending = false;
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
        deferred = false;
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
            selected.detach(this);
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
