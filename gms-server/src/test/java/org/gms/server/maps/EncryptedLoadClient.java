package org.gms.server.maps;

import io.netty.buffer.ByteBuf;
import io.netty.channel.AdaptiveRecvByteBufAllocator;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.EventLoop;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.codec.ByteToMessageDecoder;
import org.gms.net.opcodes.SendOpcode;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.management.ManagementFactory;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.IdentityHashMap;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 独立 JVM 的压测接收端。只使用父进程新建的本机回环端口和管道，不接收服务器地址、账号或游戏资源。
 * 父进程等待 LOAD_READY，发 GO_AFTER 加相对延时毫秒，收到 LOAD_DONE 后核对服务端状态再发 CLOSE。
 * 两端绝对时钟仅约定起点。每个耗时均在本进程使用单调时钟计算。
 */
public final class EncryptedLoadClient implements AutoCloseable {
    private static final long SECOND = TimeUnit.SECONDS.toNanos(1);
    private final int port, players, rounds, slow, threads, divisor, warmup;
    private final EncryptedSkillScene skills;
    private final NioEventLoopGroup group;
    private final List<Receiver> peers = new ArrayList<>();
    private final List<Socket> sockets = new ArrayList<>();
    private final AtomicReference<Throwable> failure = new AtomicReference<>();
    private final ArrayBlockingQueue<String> commands = new ArrayBlockingQueue<>(4);
    private final CountDownLatch received;
    private final CountDownLatch fieldBarriers;
    private final AtomicLongArray sentAt, replied;
    private final long[] sendLag;
    private final AtomicLongArray writes;
    // 每个事件循环独享分段统计。避免为每个玩家再分配全部 30 秒直方图。
    private final IdentityHashMap<EventLoop, BroadcastTiming[]> windows = new IdentityHashMap<>();
    // 控制线程单写。精确定时等待循环只读标记，避免每次自旋进入控制队列锁。
    private volatile boolean stopDispatch;
    private long start;
    private int sent;
    private long sentEnd;
    private double writerCpuMs = -1, encoderCpuMs = -1;

    private EncryptedLoadClient(String[] args) {
        if (args.length < 8 || args.length > 11) throw new IllegalArgumentException("Expected load test parameters");
        port = number(args[0], 1024, 65535);
        if (port == 8484 || port == 8686 || port == 3306 || port == 33060 || port >= 7575 && port <= 7599) {
            throw new IllegalArgumentException("Expected a new scratch listener");
        }
        players = number(args[1], 2, 1000);
        rounds = number(args[2], 1, 3000);
        slow = number(args[3], 0, 10);
        threads = args.length > 8 ? number(args[8], 1, 32) : 4;
        divisor = args.length > 9 ? number(args[9], 1, 60) : 1;
        if (rounds * divisor > 3000) throw new IllegalArgumentException("Duration exceeds 3000 seconds");
        warmup = args.length > 10 ? number(args[10], 0, rounds - 1) : 0;
        if (!"true".equals(args[7]) && !"false".equals(args[7])) throw new IllegalArgumentException("longLines");
        skills = new EncryptedSkillScene(new int[]{Integer.parseInt(args[4]), Integer.parseInt(args[5]),
                Integer.parseInt(args[6])}, Boolean.parseBoolean(args[7]));
        received = new CountDownLatch(players);
        fieldBarriers = new CountDownLatch(players);
        sentAt = new AtomicLongArray(players * rounds);
        replied = new AtomicLongArray(players * rounds);
        sendLag = new long[players * rounds];
        writes = Boolean.getBoolean("maple.diagnose") ? new AtomicLongArray(sendLag.length) : null;
        group = new NioEventLoopGroup(threads);
    }

    private static int number(String value, int min, int max) {
        int n = Integer.parseInt(value);
        if (n < min || n > max) throw new IllegalArgumentException("Parameter out of bounds");
        return n;
    }

    public static void main(String[] args) throws Exception {
        try (var client = new EncryptedLoadClient(args)) {
            client.run();
        }
    }

    private void check() {
        Throwable problem = failure.get();
        if (problem != null) throw new AssertionError("Load client failed", problem);
    }

    private void readControl() {
        try (var input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.US_ASCII))) {
            for (String line; (line = input.readLine()) != null;) {
                if (!commands.offer(line)) throw new IOException("Unexpected control message");
                if (line.equals("CLOSE")) {
                    stopDispatch = true;
                    return;
                }
            }
            throw new IOException("Parent input closed");
        } catch (IOException error) {
            failure.compareAndSet(null, error);
        }
    }

    private String control() throws Exception {
        long deadline = System.nanoTime() + 180 * SECOND;
        while (System.nanoTime() < deadline) {
            check();
            String command = commands.poll(100, TimeUnit.MILLISECONDS);
            if (command != null) return command;
        }
        throw new IOException("Control message timeout");
    }

    private void open() throws Exception {
        try (var login = Boolean.getBoolean("maple.login") ? new ScratchLoginPeer(control()) : null) {
            openChannels(login);
        }
    }

    // 同一事件循环负责解码和兑现施法写操作。大积压时限制一次就绪事件的读取量，
    // 让轮询能及时回到写任务。保留 TCP 余下字节，跨块帧由已有解码器累积处理。
    static AdaptiveRecvByteBufAllocator fairReads() {
        var allocator = new AdaptiveRecvByteBufAllocator(512, 2048, 16384);
        allocator.maxMessagesPerRead(1);
        return allocator;
    }

    private void openChannels(ScratchLoginPeer login) throws Exception {
        var endpoint = new InetSocketAddress("127.0.0.1", port);
        long began = System.nanoTime();
        long[] started = login == null ? null : login.submitTogether(players);
        // 服务端按 accept 顺序绑定夹具角色。只有建连及握手串行，后续验证响应按各自到达顺序推进。
        for (int id = 1; id <= players + slow; id++) {
            check();
            var socket = SocketChannel.open().socket();
            sockets.add(socket);
            if (id > players) socket.setReceiveBufferSize(1024);
            socket.setTcpNoDelay(true);
            socket.setSoTimeout(login == null ? 15000 : ScratchLoginPeer.TIMEOUT_MS);
            socket.connect(endpoint, 5000);
            var wire = new Encrypted083Peer(socket);
            // 观察连接握手后不读游戏包，由服务端验证有界队列将它们关闭。
            if (id > players) continue;
            var peer = new Receiver(id, wire, new NioSocketChannel(socket.getChannel()),
                    login == null ? null : new ScratchLoginPeer.Field(id, players));
            peers.add(peer);
            if (LoadDispatch.usePreciseClock(Boolean.getBoolean("maple.preciseDispatch"), players, divisor * SECOND)) {
                peer.channel.config().setRecvByteBufAllocator(fairReads());
            }
            peer.channel.pipeline().addLast(peer);
            group.register(peer.channel).sync();
            peer.byTime = windows.computeIfAbsent(peer.channel.eventLoop(), ignored -> {
                var parts = new BroadcastTiming[Math.ceilDiv(rounds * divisor, 30)];
                Arrays.setAll(parts, index -> new BroadcastTiming());
                return parts;
            });
        }
        if (login != null) enterFields(login, began, started);
    }

    private void awaitLogin(CountDownLatch latch, long began) throws Exception {
        while (!latch.await(100, TimeUnit.MILLISECONDS)) {
            check();
            if (System.nanoTime() - began >= TimeUnit.MILLISECONDS.toNanos(ScratchLoginPeer.TIMEOUT_MS)) {
                throw new IOException("Isolated field entry timed out, remaining=" + latch.getCount());
            }
            if (!commands.isEmpty()) throw new IOException("Stopped during field entry");
        }
        check();
    }

    private void enterFields(ScratchLoginPeer login, long began, long[] started) throws Exception {
        var requests = new CountDownLatch(players);
        var entries = new AtomicInteger();
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            try {
                for (var peer : peers) {
                    workers.execute(() -> {
                        try {
                            login.awaitAuthentication(peer.id);
                            login.withEntryPermit(() -> {
                                check();
                                // 频道握手后已接管至 NIO。保留原会话的出站编码状态，不重建连接或轮询服务器。
                                byte[] request = login.select(peer.id);
                                peer.channel.writeAndFlush(peer.wire.encode(request)).sync();
                                peer.entered.await();
                                return null;
                            });
                            requests.countDown();
                            int completed = entries.incrementAndGet();
                            if (completed % 100 == 0) System.out.println("LOGIN_PROGRESS completed=" + completed);
                        } catch (Throwable problem) {
                            failure.compareAndSet(null, problem);
                        }
                    });
                }
                awaitLogin(requests, began);
                // 所有请求先释放配额，各频道的 NIO 读循环独立接收其他角色和最后一个 CLIENT_CONFIG。
                awaitLogin(fieldBarriers, began);
            } catch (Exception | Error problem) {
                workers.shutdownNow();
                login.close();
                throw problem;
            }
        }
        check();
        var latencies = new long[players];
        long frames = 0, spawns = 0, unique = 0, elapsed = 0, barrier = 0;
        for (var peer : peers) {
            latencies[peer.id - 1] = peer.enteredAt - started[peer.id - 1];
            elapsed = Math.max(elapsed, peer.enteredAt - began);
            barrier = Math.max(barrier, peer.barrierAt - began);
            frames += peer.field.frames();
            spawns += peer.field.spawns();
            unique += peer.field.uniqueSpawns();
        }
        System.out.printf(Locale.ROOT, "LOGIN_DONE selected=%d entered=%d elapsedMs=%.3f %s%n", players, players,
                elapsed / 1e6, MapleMapSustainedCombatTest.Metrics.percentiles("login", latencies));
        System.out.printf(Locale.ROOT, "FIELD_CLIENT players=%d setField=%d uniqueSpawns=%d spawnFrames=%d "
                        + "frames=%d barriers=%d maxRequests=%d elapsedMs=%.3f%n",
                players, players, unique, spawns, frames, players, login.peakRequests(), barrier / 1e6);
    }

    private void run() throws Exception {
        Thread.ofPlatform().daemon().name("load-control").start(this::readControl);
        open();
        boolean exact = LoadDispatch.usePreciseClock(Boolean.getBoolean("maple.preciseDispatch"), players, divisor * SECOND);
        System.out.printf(Locale.ROOT, "LOAD_READY players=%d slow=%d rounds=%d rateDivisor=%d warmup=%d readerThreads=%d observers=1 precise=%s %s%n",
                players, slow, rounds, divisor, warmup, group.executorCount(), exact,
                exact ? LoadDispatch.PROFILE : "readPolicy=default");
        System.out.flush();
        String go = control();
        if (!go.startsWith("GO_AFTER ")) throw new IOException("Missing start time");
        long delayMs = Long.parseLong(go.substring(9).trim());
        if (delayMs < 0 || delayMs > 60000) throw new IOException("Stale start time");
        start = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(delayMs);
        long end;
        try (var pulse = writes == null ? null : new SplitPulse("CLIENT", group, start, divisor * SECOND * rounds)) {
            end = runCasts();
        }
        check();
        skills.verifyClientEnd(players, rounds);
        reportObservers();
        long frameCount = frames();
        if (frameCount != (long) sent * (players + 3)) throw new AssertionError("Frame count mismatch");
        // 只在全部回包收齐后执行，保留冷启动时迟到的回包。按计划施法序号切片，不依赖两端对时。
        int opening = Math.min(sent, Math.ceilDiv(30 * players, divisor));
        System.out.printf(Locale.ROOT, "LOAD_OPENING %s %s %s %s%n",
                metric("firstRoundReply", 0, players, true, false),
                metric("firstRoundLag", 0, players, false, false),
                metric("first30Reply", 0, opening, true, false),
                metric("first30Lag", 0, opening, false, false));
        int skip = warmup * players;
        if (writes != null) SplitTiming.reportClient(sendLag, replied, writes, players, divisor);
        else {
            long[] planned = new long[sent];
            for (int i = 0; i < sent; i++) planned[i] = sendLag[i] + replied.get(i);
            System.out.println("CLIENT_TIMING " + summarize("plannedReply", planned, planned.length));
        }
        System.out.printf(Locale.ROOT, "LOAD_DONE sent=%d frames=%d broadcasts=%d steadyCasts=%d "
                        + "sendEndMs=%.3f receiptEndMs=%.3f %s %s %s %s%n",
                sent, frameCount, (long) sent * (players - 1), sent - skip,
                (sentEnd - start) / 1e6, (end - start) / 1e6,
                metric("hpReply", 0, true, false), metric("sendLag", 0, false, false),
                metric("steadyHpReply", skip, true, false), metric("steadySendLag", skip, false, false));
        System.out.flush();
        if (!"CLOSE".equals(control())) throw new IOException("Expected CLOSE");
        check();
    }

    private void reportObservers() {
        var all = new BroadcastTiming();
        for (var peer : peers) {
            System.out.println("OBSERVER id=" + peer.id + " " + peer.receipts.metrics((long) (players - 1) * rounds));
            all.merge(peer.receipts);
        }
        int from = 0;
        for (int bucket = 0; from < sent; bucket++) {
            int to = Math.min(sent, Math.ceilDiv((bucket + 1) * 30 * players, divisor));
            var slice = new BroadcastTiming();
            for (var parts : windows.values()) slice.merge(parts[bucket]);
            if (to > from) System.out.println("OBSERVER_SLICE bucket=" + (bucket + 1) + " "
                    + slice.metrics((long) (to - from) * (players - 1)));
            from = to;
        }
        System.out.println("OBSERVER_TOTAL observers=" + players + " " + all.metrics((long) sent * (players - 1)));
    }

    private long frames() {
        long total = 0;
        for (var peer : peers) total += peer.frames;
        return total;
    }

    private long runCasts() throws Exception {
        long period = divisor * SECOND;
        var dispatch = new LoadDispatch(players, start, period, sendLag, sentAt, writes,
                failure, () -> stopDispatch);
        var cpu = ManagementFactory.getThreadMXBean();
        var submitted = new CountDownLatch(1);
        var stopReports = new CountDownLatch(1);
        // 登录和进图均已完成。只有精确模式才移交各连接的发送方向给独立编码者。
        var encoder = dispatch.precise() ? Thread.ofPlatform().name("load-encode").daemon().unstarted(() -> {
            try {
                long before = cpu.isCurrentThreadCpuTimeSupported() ? cpu.getCurrentThreadCpuTime() : -1;
                dispatch.encodeAhead(index -> {
                    var peer = peers.get(index % players);
                    try {
                        return peer.wire.encode(skills.request(peer.id, index / players));
                    } catch (IOException problem) {
                        throw new UncheckedIOException(problem);
                    }
                });
                long after = before >= 0 ? cpu.getCurrentThreadCpuTime() : -1;
                if (before >= 0 && after >= before) encoderCpuMs = (after - before) / 1e6;
            } catch (Throwable problem) {
                failure.compareAndSet(null, problem);
            }
        }) : null;
        // 仍由唯一发送者按计划提交，预编码成功不计入已发送前缀。
        // 仅 1 ms 定时提交线程请求 Java 优先级 7。接收、编码、游戏服及系统进程优先级不变。
        var writer = Thread.ofPlatform().name("load-dispatch").daemon()
                .priority(dispatch.writerPriority()).unstarted(() -> {
            try {
                long before = cpu.isCurrentThreadCpuTimeSupported() ? cpu.getCurrentThreadCpuTime() : -1;
                for (int index = 0; index < sendLag.length; index++) {
                    var peer = peers.get(index % players);
                    var frame = encoder == null ? peer.wire.encode(skills.request(peer.id, index / players))
                            : dispatch.nextFrame(index);
                    dispatch.submit(index, peer.channel, frame);
                }
                sentEnd = System.nanoTime();
                long after = before >= 0 ? cpu.getCurrentThreadCpuTime() : -1;
                if (before >= 0 && after >= before) writerCpuMs = (after - before) / 1e6;
            } catch (Throwable problem) {
                failure.compareAndSet(null, problem);
            } finally {
                submitted.countDown();
            }
        });
        var reporter = Thread.ofPlatform().name("load-progress").daemon().unstarted(() -> {
            try {
                reportProgress(dispatch, stopReports);
            } catch (Throwable problem) {
                failure.compareAndSet(null, problem);
            }
        });
        try {
            reporter.start();
            if (encoder != null) encoder.start();
            writer.start();
            while (!submitted.await(50, TimeUnit.MILLISECONDS)) {
                check();
                if (!commands.isEmpty()) throw new IOException("Stopped by parent");
                if (System.nanoTime() - start > period * rounds + 120 * SECOND) {
                    System.out.println("LOAD_TIMEOUT submitted=" + dispatch.submitted() + " " + dispatch.progressMetrics());
                    System.out.flush();
                    throw new IOException("Incomplete cast submissions: " + dispatch.submitted());
                }
            }
            check();
            sent = dispatch.submitted();
            if (sent != sendLag.length) throw new IOException("Incomplete cast schedule");
            while (!received.await(50, TimeUnit.MILLISECONDS)) {
                check();
                if (!commands.isEmpty()) throw new IOException("Stopped by parent");
                if (System.nanoTime() - sentEnd > 180 * SECOND) {
                    throw new IOException("Missing replies for " + received.getCount());
                }
            }
            long end = System.nanoTime();
            long minGap = Long.MAX_VALUE, maxGap = 0, stalls = 0;
            for (int i = 1; i < sent; i++) {
                long gap = sentAt.get(i) - sentAt.get(i - 1);
                minGap = Math.min(minGap, gap);
                maxGap = Math.max(maxGap, gap);
                if (gap >= TimeUnit.MILLISECONDS.toNanos(10)) stalls++;
            }
            dispatch.verifySchedule();
            if (encoder != null) {
                encoder.join(5000);
                if (encoder.isAlive()) throw new IOException("Encoder did not stop");
                check();
                System.out.printf(Locale.ROOT, "LOAD_ENCODING encoderCpuMs=%.3f %s%n",
                        encoderCpuMs, dispatch.pipelineMetrics());
            }
            System.out.printf(Locale.ROOT,
                    "LOAD_CLOCK precise=%s writerPriority=%d writerCpuMs=%.3f minGapNs=%d maxGapMs=%.3f gaps10ms=%d %s%n",
                    dispatch.precise(), writer.getPriority(), writerCpuMs, minGap, maxGap / 1e6, stalls,
                    dispatch.waitMetrics());
            return end;
        } finally {
            stopReports.countDown();
            if (encoder != null) {
                encoder.interrupt();
                dispatch.closePrepared();
            }
            writer.interrupt();
            writer.join(5000);
            reporter.join(5000);
            if (encoder != null) encoder.join(5000);
            if (writer.isAlive() || reporter.isAlive() || encoder != null && encoder.isAlive()) {
                throw new IOException("Load workers did not stop");
            }
        }
    }

    private void reportProgress(LoadDispatch dispatch, CountDownLatch stop) throws InterruptedException {
        int from = 0;
        long interval = 30 * SECOND;
        long next = start + interval;
        while (!stop.await(Math.max(0L, next - System.nanoTime()), TimeUnit.NANOSECONDS)) {
            int to = dispatch.submitted();
            long elapsed = System.nanoTime() - start;
            System.out.printf(Locale.ROOT, "LOAD_PROGRESS elapsedMs=%.3f sent=%d frames=%d %s%n",
                    elapsed / 1e6, to, frames(), recentMetrics(sendLag, replied, from, to));
            if (dispatch.precise()) {
                System.out.println("LOAD_PIPELINE submitted=" + to + " " + dispatch.progressMetrics());
            }
            System.out.flush();
            from = to;
            next += interval;
        }
    }

    // 进度窗口是已提交前缀的瞬时视图。延迟到下一窗口的回复仍进入最终的全量和按计划统计。
    static String recentMetrics(long[] lag, AtomicLongArray replies, int from, int to) {
        long[] delays = Arrays.copyOfRange(lag, from, to);
        long[] actual = new long[to - from];
        long[] planned = new long[to - from];
        int size = 0;
        for (int i = from; i < to; i++) {
            long reply = replies.get(i);
            if (reply == 0) continue;
            actual[size] = reply;
            planned[size++] = lag[i] + reply;
        }
        return summarize("recentHpReply", actual, size) + " "
                + summarize("recentSendLag", delays, delays.length) + " "
                + summarize("recentPlannedReply", planned, size) + " recentPending=" + (to - from - size);
    }

    private String metric(String name, int from, boolean hp, boolean partial) {
        return metric(name, from, sent, hp, partial);
    }

    private String metric(String name, int from, int to, boolean hp, boolean partial) {
        long[] values = new long[to - from];
        int size = 0;
        for (int i = from; i < to; i++) {
            long value = hp ? replied.get(i) : sendLag[i];
            if (hp && value == 0) {
                if (partial) continue;
                throw new AssertionError("Missing cast reply " + i);
            }
            values[size++] = value;
        }
        return summarize(name, values, size);
    }

    private static String summarize(String name, long[] values, int size) {
        if (size == 0) return name + "Samples=0";
        Arrays.sort(values, 0, size);
        return String.format(Locale.ROOT, "%sSamples=%d %sP50ms=%.3f %sP95ms=%.3f %sP99ms=%.3f %sMaxMs=%.3f",
                name, size, name, values[(int) Math.ceil(size * .50) - 1] / 1e6,
                name, values[(int) Math.ceil(size * .95) - 1] / 1e6,
                name, values[(int) Math.ceil(size * .99) - 1] / 1e6, name, values[size - 1] / 1e6);
    }

    @Override public void close() throws Exception {
        for (var peer : peers) peer.channel.close();
        for (var socket : sockets) {
            try { socket.close(); } catch (IOException ignored) {}
        }
        var closing = group.shutdownGracefully(0, 10, TimeUnit.SECONDS);
        if (!closing.await(15, TimeUnit.SECONDS)) throw new IOException("Load reader shutdown timed out");
        if (!closing.isSuccess()) throw new IOException("Load reader shutdown failed", closing.cause());
    }

    private static int intLE(byte[] packet, int p) {
        return packet[p] & 255 | (packet[p + 1] & 255) << 8 | (packet[p + 2] & 255) << 16 | packet[p + 3] << 24;
    }

    /** 每个连接始终在自己的 NIO 循环上验包，不保留广播明文或数十亿条逐帧时间戳。 */
    private final class Receiver extends ByteToMessageDecoder {
        private final int id;
        private final Encrypted083Peer wire;
        private final NioSocketChannel channel;
        private final ScratchLoginPeer.Field field;
        private final CountDownLatch entered = new CountDownLatch(1);
        private long enteredAt, barrierAt;
        private final int[] attacks = new int[players + 1];
        private final BroadcastTiming receipts = new BroadcastTiming();
        private BroadcastTiming[] byTime;
        private final int expected = rounds * (players + 3);
        private int stats, hp, mask;
        private volatile int frames;

        Receiver(int id, Encrypted083Peer wire, NioSocketChannel channel, ScratchLoginPeer.Field field) {
            this.field = field;
            this.id = id;
            this.wire = wire;
            this.channel = channel;
        }

        @Override protected void decode(ChannelHandlerContext context, ByteBuf input, List<Object> output)
                throws IOException {
            byte[] plain = wire.tryReceive(input);
            if (plain == null) return;
            if (field != null && !field.complete()) {
                boolean beforeEntry = !field.entered();
                try {
                    field.accept(plain);
                } catch (IOException invalid) {
                    // 只有已解码的协议断言，不记录身份验证内容。先输出首个错误，避免被断线异常遮蔽。
                    if (failure.compareAndSet(null, invalid)) System.out.println("FIELD_INVALID " + invalid.getMessage());
                    throw invalid;
                }
                if (beforeEntry && field.entered()) {
                    enteredAt = System.nanoTime();
                    entered.countDown();
                }
                if (field.complete()) {
                    barrierAt = System.nanoTime();
                    fieldBarriers.countDown();
                }
                return;
            }
            int opcode = plain[0] & 255 | (plain[1] & 255) << 8;
            if (opcode == SendOpcode.MAGIC_ATTACK.getValue()) {
                int actor = intLE(plain, 2);
                if (actor < 1 || actor > players || actor == id || attacks[actor] >= rounds) {
                    throw new IOException("Unexpected attacker " + actor);
                }
                long decoded = System.nanoTime();
                int round = attacks[actor]++;
                skills.verifyAttack(plain, actor, round);
                // 使用已验证的施法者和逐人轮次，不能用全局收包顺序推测广播来源。
                int index = round * players + actor - 1;
                long submitted = sentAt.get(index);
                long due = start + (long) index * divisor * SECOND / players;
                receipts.record(submitted, due, decoded);
                byTime[index * divisor / (30 * players)].record(submitted, due, decoded);
            } else if (opcode == SendOpcode.STAT_CHANGED.getValue()) {
                if (stats >= rounds || hp != stats * 3) throw new IOException("Unexpected stat order");
                skills.verifyStats(plain, id, stats++);
            } else if (opcode == SendOpcode.SHOW_MONSTER_HP.getValue()) {
                if (plain.length != 7 || hp / 3 + 1 != stats) throw new IOException("Unexpected HP order");
                mask |= skills.verifyHp(intLE(plain, 2), plain[6] & 255);
                if (++hp % 3 == 0) {
                    if (mask != 7) throw new IOException("Duplicate target");
                    mask = 0;
                    int index = (stats - 1) * players + id - 1;
                    long before = sentAt.get(index);
                    if (before == 0) throw new IOException("Unsent cast reply");
                    replied.set(index, Math.max(1L, System.nanoTime() - before));
                }
            } else throw new IOException("Unexpected response " + opcode);
            if (++frames == expected) {
                if (stats != rounds || hp != rounds * 3) throw new IOException("Incomplete casts");
                for (int actor = 1; actor <= players; actor++) {
                    if (attacks[actor] != (actor == id ? 0 : rounds)) throw new IOException("Missing broadcasts");
                }
                received.countDown();
            } else if (frames > expected) throw new IOException("Trailing frame " + id);
        }

        @Override public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
            failure.compareAndSet(null, cause);
            ctx.close();
        }

        @Override public void channelInactive(ChannelHandlerContext ctx) throws Exception {
            super.channelInactive(ctx);
            if (frames != expected) failure.compareAndSet(null, new IOException("Short read " + id + " frames=" + frames));
        }
    }
}
