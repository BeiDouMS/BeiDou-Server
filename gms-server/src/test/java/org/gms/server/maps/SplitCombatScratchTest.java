package org.gms.server.maps;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioSocketChannel;
import org.apache.ibatis.datasource.pooled.PooledDataSource;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.manager.ServerManager;
import org.gms.net.PacketProcessor;
import org.gms.net.netty.AbstractServer;
import org.gms.net.netty.ChannelIngress;
import org.gms.net.netty.ChannelOutbox;
import org.gms.net.opcodes.RecvOpcode;
import org.gms.net.packet.Packet;
import org.gms.net.server.Server;
import org.gms.net.server.channel.handlers.MagicDamageHandler;
import org.gms.service.HexaMatrixService;
import org.gms.net.server.task.CharacterSavePacer;
import org.gms.util.DatabaseConnection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.nio.channels.ServerSocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import static org.gms.server.maps.MapleMapSustainedCombatTest.Metrics.percentiles;
import static org.gms.server.maps.MapleMapSustainedCombatTest.assign;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 仅在隔离 JVM 运行。客户端使用单独进程和回环端口，禁止把 JDBC 连接参数交给子进程。 */
@ExtendWith(ScratchFieldEntry.Init.class)
@EnabledIfSystemProperty(named = "maple.split", matches = "true")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_DATADIR", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PASSWORD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
class SplitCombatScratchTest {
    private static final boolean LOGIN = Boolean.getBoolean("maple.login");
    private static final int PLAYERS = Integer.getInteger("maple.active", 1000);
    private static final int ROUNDS = Integer.getInteger("maple.rounds", 1830);
    private static final int DIVISOR = Integer.getInteger("maple.interval", 1);
    private static final int PASSES = Integer.getInteger("maple.passes", 31);
    // 保留既有四人倍数小场景。同一角色所有轮次必须始终归属同一条保存线程。
    private static final int LANES = PLAYERS % CharacterSavePacer.MAX_IN_FLIGHT == 0
            ? CharacterSavePacer.MAX_IN_FLIGHT : 4;
    private static final int WARMUP = Math.min(30, ROUNDS / 4);
    private static final int SLOW = Integer.getInteger("maple.slow", 0);
    private static final long WINDOW = TimeUnit.SECONDS.toNanos((long) ROUNDS * DIVISOR);
    static {
        if (PLAYERS < 8 || PLAYERS > 1000 || PLAYERS % LANES != 0 || ROUNDS < 2 || ROUNDS > 3000
                || PASSES < 2 || PASSES > 100 || SLOW < 0 || SLOW > 10 || DIVISOR < 1 || DIVISOR > 60
                || ROUNDS * DIVISOR > 3000) throw new IllegalArgumentException("Invalid split load parameters");
    }

    private final AtomicReference<Throwable> failure = new AtomicReference<>();
    private final List<Peer> peers = new ArrayList<>();
    private final long[] wait = new long[PLAYERS * ROUNDS], game = new long[PLAYERS * ROUNDS];
    private final SplitTiming timing = Boolean.getBoolean("maple.diagnose") ? new SplitTiming(game.length) : null;
    private final long[] admission = new long[PLAYERS * PASSES], borrow = new long[admission.length];
    private final long[] began = new long[PLAYERS * PASSES];
    private final long[] saves = new long[PLAYERS * PASSES], completed = new long[saves.length];
    private final SaveProgress saveProgress = new SaveProgress();
    private final AtomicLong first = new AtomicLong(Long.MAX_VALUE), last = new AtomicLong();
    private final CountDownLatch ready = new CountDownLatch(1), received = new CountDownLatch(1);
    private SplitCpuPlan cpu;
    private long start, peakWrites, peakPending;
    private volatile boolean stopping, battling;

    @Test @Timeout(value = 60, unit = TimeUnit.MINUTES)
    void sustainedEncryptedCasts() throws Exception {
        assertNull(ServerManager.getApplicationContext());
        cpu = SplitCpuPlan.prepare(LOGIN);
        var scene = new MapleMapBroadcastFixture(PLAYERS + SLOW);
        var ds = MapleMapNetworkCombatTest.scratchDataSource();
        String schema = "bd_wire_" + UUID.randomUUID().toString().replace("-", "");
        try (var control = ds.getConnection(); var admin = control.createStatement()) {
            MapleMapNetworkCombatTest.verifyInstance(control);
            admin.execute("CREATE DATABASE " + schema);
            try (AutoCloseable cleanup = () -> admin.execute("DROP DATABASE " + schema);
                 var db = MapleMapNetworkCombatTest.inCatalog(ds, schema)) {
                MapleMapSustainedCombatTest.populate(db, scene);
                TransactionalEngineScratchMysqlTest.migrateAndCheckArea(db);
                var pool = new PooledDataSource(ds);
                pool.setPoolMaximumActiveConnections(10);
                pool.setPoolMaximumIdleConnections(10);
                pool.setPoolMaximumCheckoutTime(180000);
                try (var skills = new EncryptedSkillScene(scene, ROUNDS)) {
                    if (LOGIN) ScratchFieldEntry.bindData(db, pool, PLAYERS);
                    else for (int i = 0; i < PLAYERS; i++) skills.prepare(scene.clients[i].getPlayer());
                    var extra = EncryptedSaveFixture.populate(db, scene, PLAYERS, pool);
                    System.out.println("SPLIT_SEEDED players=" + PLAYERS);
                    byte[] nonce = new byte[24];
                    new java.security.SecureRandom().nextBytes(nonce);
                    String password = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(nonce);
                    try (var auth = LOGIN ? ScratchLogin.seed(db, pool, scene, PLAYERS, password, skills, extra) : null) {
                        run(scene, skills, extra, db, pool, auth, password);
                    }
                } finally {
                    pool.forceCloseAll();
                    for (int id = 1; id <= PLAYERS; id++) HexaMatrixService.clearCache(id);
                }
            }
        }
    }

    private Process client(int port, int loginPort, EncryptedSkillScene skills) throws Exception {
        var ids = skills.targetIds();
        String cp = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        var file = Files.createTempFile("wire083-", ".args");
        try {
            Files.writeString(file, "-cp \"" + cp.replace('\\', '/') + "\"\n", StandardCharsets.UTF_8);
            var builder = SplitLoadProcess.builder(port, loginPort, file, timing != null,
                    List.of(Integer.toString(port), Integer.toString(PLAYERS),
                    Integer.toString(ROUNDS), Integer.toString(SLOW), Integer.toString(ids[0]), Integer.toString(ids[1]),
                    Integer.toString(ids[2]), Boolean.toString(skills.longLines()),
                    Integer.getInteger("maple.readers", 8).toString(), Integer.toString(DIVISOR), Integer.toString(WARMUP)));
            Process child = builder.start();
            Thread.ofPlatform().daemon().start(() -> {
                try (BufferedReader output = child.inputReader()) {
                    boolean measured = false;
                    for (String line; (line = output.readLine()) != null;) {
                        if (timing != null && line.startsWith("SAMPLE ")) {
                            timing.accept(line);
                            continue;
                        }
                        System.out.println(line);
                        if (line.startsWith("LOAD_READY ")) {
                            if (!line.contains(" observers=1 ")) throw new IOException("Missing observer timing support");
                            if (LoadDispatch.usePreciseClock(Boolean.getBoolean("maple.preciseDispatch"),
                                    PLAYERS, TimeUnit.SECONDS.toNanos(DIVISOR))
                                    && (!line.endsWith(" precise=true " + LoadDispatch.PROFILE)
                                    || !line.contains(" decodeThreads=" + Integer.getInteger("maple.decodeLoops", 8) + " "))) {
                                throw new IOException("Load client does not support requested precise dispatch");
                            }
                            ready.countDown();
                        }
                        if (line.startsWith("OBSERVER_TOTAL observers=" + PLAYERS + " samples="
                                + ((long) PLAYERS * (PLAYERS - 1) * ROUNDS) + " ")) measured = true;
                        if (line.startsWith("LOAD_DONE ")) {
                            if (!measured) throw new IOException("Missing observer receipts");
                            received.countDown();
                        }
                    }
                    if (!stopping) throw new IOException("Unexpected load client exit");
                } catch (Throwable problem) {
                    failure.compareAndSet(null, problem);
                } finally {
                    try { Files.deleteIfExists(file); } catch (IOException ignored) {}
                }
            });
            System.out.println("SPLIT_PID server=" + ProcessHandle.current().pid()
                    + (System.getProperty("maple.clientSsh", "").isEmpty() ? " client=" : " ssh=") + child.pid());
            return child;
        } catch (Exception ex) {
            Files.deleteIfExists(file);
            throw ex;
        }
    }

    private void check() {
        if (failure.get() != null) throw new AssertionError("Split load failed", failure.get());
    }

    private void await(BooleanSupplier condition, long deadline) throws InterruptedException {
        while (!condition.getAsBoolean()) {
            check();
            if (System.nanoTime() > deadline) fail("Stage timed out");
            Thread.sleep(10);
        }
        check();
    }

    private NioSocketChannel accept(ServerSocketChannel listener, long deadline) throws Exception {
        while (System.nanoTime() < deadline) {
            check();
            var socket = listener.accept();
            if (socket != null) return new NioSocketChannel(socket);
            Thread.sleep(1);
        }
        throw new IOException("Incomplete handshake");
    }

    private void run(MapleMapBroadcastFixture scene, EncryptedSkillScene skills, EncryptedSaveFixture extra,
                     Connection db, PooledDataSource pool, ScratchLogin auth, String password) throws Exception {
        long cold = System.nanoTime();
        int prepared = Boolean.getBoolean("maple.skipPreparation") ? 0 : org.gms.net.netty.ChannelPreparation.prepare();
        System.out.printf(Locale.ROOT, "SPLIT_PREPARE frames=%d ms=%.3f%n", prepared, (System.nanoTime() - cold) / 1e6);
        int threads = Integer.getInteger("maple.loops", AbstractServer.workerThreads());
        var loops = new NioEventLoopGroup(threads);
        System.out.println("SPLIT_IO workers=" + loops.executorCount());
        Process child = null;
        var logins = new ArrayList<NioSocketChannel>();
        var admissions = new ArrayList<ChannelIngress>();
        try (var listener = ServerSocketChannel.open();
             var entry = LOGIN ? ServerSocketChannel.open() : null) {
            int loginPort = 0;
            if (entry != null) {
                entry.bind(new InetSocketAddress("127.0.0.1", 0));
                entry.configureBlocking(false);
                loginPort = ((InetSocketAddress) entry.getLocalAddress()).getPort();
            }
            listener.bind(new InetSocketAddress("127.0.0.1", 0));
            listener.configureBlocking(false);
            int port = ((InetSocketAddress) listener.getLocalAddress()).getPort();
            var ctor = PacketProcessor.class.getDeclaredConstructor();
            ctor.setAccessible(true);
            var processor = ctor.newInstance();
            processor.registerHandler(RecvOpcode.MAGIC_ATTACK, new MagicDamageHandler());
            child = client(port, loginPort, skills);
            if (cpu != null) cpu.beforeLogin(child);
            try (var commands = new PrintWriter(child.outputWriter(), true)) {
                long loginStart = System.nanoTime();
                if (LOGIN) commands.println("FIXTURE_BURST " + loginPort + " " + port + " " + password);
                var timeout = System.nanoTime() + TimeUnit.SECONDS.toNanos(LOGIN ? 900 : 150);
                if (LOGIN) {
                    for (int id = 1; id <= PLAYERS; id++) {
                        var channel = accept(entry, timeout);
                        logins.add(channel);
                        channel.config().setTcpNoDelay(true);
                        var client = auth.login(id, channel, port);
                        var greeting = new Encrypted083Peer.Handshake();
                        var input = new ChannelIngress(client);
                        admissions.add(input);
                        channel.pipeline().addLast(greeting.codec(), input);
                        loops.register(channel).sync();
                        greeting.hello(channel, client);
                    }
                }
                // 所有密码请求同步起跑。按编号建立频道连接，客户端按认证完成顺序限并发选角进图。
                while (peers.size() < PLAYERS + SLOW) {
                    int id = peers.size() + 1;
                    var peer = new Peer(scene.clients[id - 1].getPlayer(), processor, accept(listener, timeout),
                            id <= PLAYERS ? auth : null);
                    peers.add(peer);
                    var hello = new Encrypted083Peer.Handshake();
                    peer.channel.config().setTcpNoDelay(true);
                    if (peers.size() > PLAYERS) peer.channel.config().setSendBufferSize(1024);
                    peer.channel.pipeline().addLast(hello.codec());
                    if (peer.trace != null) peer.channel.pipeline().addLast(peer.trace);
                    peer.channel.pipeline().addLast(peer.outbox, peer.input);
                    loops.register(peer.channel).sync();
                    hello.hello(peer.channel, peer);
                }
                if (cpu != null && SplitCpuPlan.lending()) {
                    await(() -> cpu.drained(PLAYERS), timeout);
                    await(() -> cpu.drained(PLAYERS) && cpu.lent(),
                            Math.min(timeout, System.nanoTime() + TimeUnit.SECONDS.toNanos(10)));
                    cpu.afterAuthentication(child, PLAYERS, loginStart);
                }
                await(() -> ready.getCount() == 0, timeout);
                // 客户端可能先读到屏障，出站统计在 flush 返回后才发布。避免以尚未计数的进图包作为战斗起点。
                await(() -> peers.subList(0, PLAYERS).stream().allMatch(peer -> {
                    var out = peer.outbox.stats();
                    return out.accepted() == out.written() && peer.input.stats().processed() == (LOGIN ? 1 : 0);
                }), timeout);
                long fieldFrames = 0, fieldFlushes = 0;
                int fieldPeak = 0;
                for (var peer : peers.subList(0, PLAYERS)) {
                    var fieldStats = peer.outbox.stats();
                    assertEquals(0, fieldStats.queued());
                    assertFalse(fieldStats.overloaded());
                    peer.baseline = fieldStats.written();
                    peer.priorFlushes = fieldStats.flushes();
                    fieldPeak = Math.max(fieldPeak, fieldStats.peakPackets());
                    fieldFlushes += peer.priorFlushes;
                    fieldFrames += peer.baseline;
                }
                if (LOGIN) System.out.printf("FIELD_WIRE frames=%d flushes=%d peakOut=%d%n",
                        fieldFrames, fieldFlushes, fieldPeak);
                if (cpu != null) cpu.beforeCombat(child, PLAYERS);
                battling = true;
                drive(commands, scene, extra, db, pool, loops);
                if (cpu != null) cpu.afterCombat(child);
                skills.verifyServerEnd(PLAYERS, ROUNDS);
                MapleMapSustainedCombatTest.verifySaved(db, true, PASSES);
                extra.verify(db, PASSES);
                // 最后一包后若等待慢事务超过 60 秒，在线判定和存档截止可能同时失败。
                // 两项都必须验证，先输出逐轮时间，不让其中一项掩盖另一项。
                assertAll("combat and login", this::report, () -> {
                    if (LOGIN) auth.verify(db);
                });
                stopping = true;
                commands.println("CLOSE");
                assertTrue(child.waitFor(30, TimeUnit.SECONDS));
                assertEquals(0, child.exitValue());
            }
        } finally {
            stopping = true;
            for (var channel : logins) channel.close();
            for (var peer : peers) peer.channel.close();
            if (child != null && child.isAlive()) {
                child.destroy();
                if (!child.waitFor(5, TimeUnit.SECONDS)) {
                    child.destroyForcibly();
                    assertTrue(child.waitFor(5, TimeUnit.SECONDS));
                }
            }
            loops.shutdownGracefully(0, 10, TimeUnit.SECONDS).sync();
            long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while ((peers.stream().anyMatch(p -> !p.input.stats().stopped())
                    || admissions.stream().anyMatch(input -> !input.stats().stopped())) && System.nanoTime() < until) {
                Thread.sleep(10);
            }
            assertTrue(peers.stream().allMatch(p -> p.input.stats().stopped()));
            assertTrue(admissions.stream().allMatch(input -> input.stats().stopped()));
        }
    }

    // 只统计取得准入后真正进入存档的任务。快照不读取其他线程仍在填写的逐次计时数组。
    private static final class SaveProgress {
        private int done, active, peak;

        synchronized void begin() {
            peak = Math.max(peak, ++active);
        }

        synchronized void end(boolean saved) {
            active--;
            if (saved) done++;
        }

        synchronized String metrics() {
            return "savesCompleted=" + done + " savesInFlight=" + active + " peakSavesInFlight=" + peak;
        }
    }

    private void drive(PrintWriter commands, MapleMapBroadcastFixture scene, EncryptedSaveFixture extra,
                       Connection db, PooledDataSource pool, NioEventLoopGroup loops) throws Exception {
        var gate = new CountDownLatch(LANES);
        var go = new CountDownLatch(1);
        var cancel = new CountDownLatch(1);
        var tasks = new ArrayList<Future<?>>();
        var workers = Executors.newScheduledThreadPool(LANES + 1);
        boolean fullOnly = Boolean.getBoolean("maple.fullOnly");
        int fullCount = CharacterSavePacer.fullCount(PLAYERS, PASSES, fullOnly);
        boolean standard = ROUNDS >= 1800 && !fullOnly && PASSES == 31;
        var pacer = standard ? new CharacterSavePacer() : CharacterSavePacer.forWindow(WINDOW, saves.length, fullCount);
        System.out.println("SAVE_PACING mode=" + (standard ? "production" : "fixed-window"));
        try {
            for (int i = 0; i < LANES; i++) {
                int lane = i;
                String schema = db.getCatalog();
                tasks.add(workers.submit(() -> {
                    try (var source = mockStatic(DatabaseConnection.class); var server = mockStatic(Server.class)) {
                        var offline = mock(Server.class, withSettings().stubOnly());
                        server.when(Server::getInstance).thenReturn(offline);
                        int[] saving = {-1};
                        source.when(DatabaseConnection::getConnection).thenAnswer(c -> {
                            long at = System.nanoTime();
                            var con = pool.getConnection();
                            if (saving[0] >= 0) borrow[saving[0]] += System.nanoTime() - at;
                            return con;
                        });
                        try (var con = pool.getConnection()) {
                            MapleMapNetworkCombatTest.verifyInstance(con);
                            assertEquals(schema, con.getCatalog());
                        }
                        gate.countDown();
                        go.await();
                        if (cancel.await(start - System.nanoTime(), TimeUnit.NANOSECONDS)) return;
                        for (int n = lane; n < saves.length; n += LANES) {
                            var player = peers.get(n % PLAYERS).getPlayer();
                            int pass = n / PLAYERS;
                            // 让长测的每轮覆盖目标时间段，慢库恢复时仍由生产节流器限制实际放行间隔。
                            if (standard && n % PLAYERS < LANES) {
                                long offset = pacer.passOffsetNanos(WINDOW, PLAYERS, PASSES, pass, fullOnly);
                                if (cancel.await(start + offset - System.nanoTime(), TimeUnit.NANOSECONDS)) return;
                                if (pass == 0) {
                                    await(() -> first.get() != Long.MAX_VALUE || cancel.getCount() == 0,
                                            start + TimeUnit.SECONDS.toNanos(30));
                                    if (cancel.getCount() == 0) return;
                                }
                            }
                            if (pass == 0 || pass == PASSES - 1) {
                                int cycle = pass == 0 ? 1 : 2;
                                assign(player, "dataString", "cycle" + cycle);
                                HexaMatrixService.getSkills(player.getId()).get(0).setSkillLevel(cycle + 1);
                                extra.dirty(player, cycle);
                            }
                            boolean force = pass == 0 || pass == PASSES - 1 || fullOnly;
                            long requested = System.nanoTime();
                            try (var slot = pacer.acquire(force || player.nextAutosaveIsFull(), player.nextAutosaveNeedsContainerBaseline(),
                                    () -> cancel.getCount() == 0 || failure.get() != null)) {
                                if (slot == null) return;
                                saving[0] = n;
                                boolean saved = false;
                                saveProgress.begin();
                                try {
                                    long at = began[n] = System.nanoTime();
                                    admission[n] = at - requested;
                                    saved = force ? player.saveCharToDB(true, null) : player.saveIncremental();
                                    assertTrue(saved, "Save failed " + n);
                                    completed[n] = System.nanoTime();
                                    saves[n] = completed[n] - at;
                                } finally {
                                    saving[0] = -1;
                                    saveProgress.end(saved);
                                }
                            }
                        }
                    } catch (Throwable error) {
                        failure.compareAndSet(null, error);
                    }
                }));
            }
            await(() -> gate.getCount() == 0, System.nanoTime() + TimeUnit.SECONDS.toNanos(60));
            workers.scheduleWithFixedDelay(() -> {
                try { scene.map.runCharacterStatUpdate(); }
                catch (Throwable error) { failure.compareAndSet(null, error); }
            }, 200, 200, TimeUnit.MILLISECONDS);
            long initial = writes(db), previous = initial;
            // 远端墙钟可能不同。各进程用自己的单调时钟计时，发送到回包的时长只在客户端计算。
            reportWindows("FIELD");
            start = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            commands.println("GO_AFTER 3000");
            go.countDown();
            try (var pulse = timing == null ? null : new SplitPulse("SERVER", loops, start, WINDOW)) {
                long mark = start;
                int tick = 0;
                long pendingTotal = 0, bucketPeak = 0;
                int observations = 0;
                long bucket = 1;
                while (received.getCount() > 0 || tasks.stream().anyMatch(t -> !t.isDone())) {
                    check();
                    if (System.nanoTime() > start + WINDOW + TimeUnit.SECONDS.toNanos(150)) {
                        reportIncomplete(tasks);
                        fail("Incomplete traffic");
                    }
                    Thread.sleep(50);
                    long now = System.nanoTime();
                    if (now - mark < TimeUnit.SECONDS.toNanos(1)) continue;
                    long current = writes(db);
                    long rate = Math.round((current - previous) * 1e9 / (now - mark));
                    peakWrites = Math.max(peakWrites, rate);
                    mark = now;
                    previous = current;
                    long measured = System.nanoTime() - start;
                    long pending = 0, handled = 0, flushed = 0;
                    for (var peer : peers.subList(0, PLAYERS)) {
                        var stats = peer.outbox.stats();
                        pending += stats.queued();
                        flushed += stats.flushes() - peer.priorFlushes;
                        handled += peer.input.stats().processed() - (LOGIN ? 1 : 0);
                    }
                    peakPending = Math.max(peakPending, pending);
                    if (measured < WINDOW) {
                        long currentBucket = 1 + measured / TimeUnit.SECONDS.toNanos(30);
                        if (bucket != currentBucket) {
                            reportQueue(bucket, observations, pendingTotal, bucketPeak);
                            bucket = currentBucket;
                            pendingTotal = bucketPeak = 0;
                            observations = 0;
                        }
                        pendingTotal += pending;
                        observations++;
                        bucketPeak = Math.max(bucketPeak, pending);
                    }
                    if (++tick % 10 == 0 || tick == 1) {
                        // sec 沿用旧采样序号。与客户端、队列和存档的时间分段对齐时使用 elapsedMs。
                        // 先排版再整行写出，避免并发存档日志插进 printf 的格式片段。
                        System.out.println(String.format(Locale.ROOT, "GAME_PROGRESS sec=%d casts=%d queued=%d flushes=%d "
                                        + "dbWritesPerSec=%d elapsedMs=%.3f %s",
                                tick, handled, pending, flushed, rate, measured / 1e6, saveProgress.metrics()));
                    }
                }
                reportQueue(bucket, observations, pendingTotal, bucketPeak);
            }
            for (var task : tasks) task.get();
            await(() -> peers.subList(0, PLAYERS).stream().allMatch(p -> p.input.stats().queued() == 0),
                    System.nanoTime() + TimeUnit.SECONDS.toNanos(10));
            long total = writes(db) - initial;
            assertTrue(total > 0);
            System.out.printf(Locale.ROOT, "DB_IO writes=%d peakPerSec=%d firstMs=%.3f completedMs=%.3f%n", total, peakWrites,
                    (Arrays.stream(completed).min().orElseThrow() - start) / 1e6,
                    (Arrays.stream(completed).max().orElseThrow() - start) / 1e6);
        } finally {
            // 网络失败时唤醒所有等待者，已经进入 JDBC 的角色走完事务，禁止继续下一次存档。
            cancel.countDown();
            go.countDown();
            workers.shutdown();
            if (!workers.awaitTermination(40, TimeUnit.SECONDS)) {
                workers.shutdownNow();
                throw new AssertionError("Save workers still active during shutdown", failure.get());
            }
        }
    }

    /** 仅在原收尾截止已过时取一次快照，不等锁外的存档任务或再查询数据库。 */
    private void reportIncomplete(List<Future<?>> tasks) {
        long elapsed = System.nanoTime() - start;
        long done = tasks.stream().filter(Future::isDone).count();
        boolean acknowledged = received.getCount() == 0;
        String progress = saveProgress.metrics();
        long casts = 0, inputPending = 0, written = 0, outputPending = 0, queued = 0, flushes = 0;
        int peakIn = 0, peakOut = 0;
        for (var peer : peers.subList(0, PLAYERS)) {
            var in = peer.input.stats();
            var out = peer.outbox.stats();
            casts += in.processed() - (LOGIN ? 1 : 0);
            inputPending += in.queued();
            written += out.written() - peer.baseline;
            outputPending += out.accepted() - out.written();
            queued += out.queued();
            flushes += out.flushes() - peer.priorFlushes;
            peakIn = Math.max(peakIn, in.peakPackets());
            peakOut = Math.max(peakOut, out.peakPackets());
        }
        // written 是服务端写出计数。只有客户端完整回报 LOAD_DONE 才标记 received=true。
        System.out.printf(Locale.ROOT, "GAME_TIMEOUT elapsedMs=%.3f tasksDone=%d tasksTotal=%d received=%s "
                        + "%s savesTotal=%d casts=%d castsTotal=%d inPending=%d frames=%d framesTotal=%d "
                        + "outPending=%d queued=%d flushes=%d peakIn=%d peakOut=%d peakPending=%d peakDbWritesPerSec=%d%n",
                elapsed / 1e6, done, tasks.size(), acknowledged, progress, saves.length, casts, game.length, inputPending,
                written, (long) game.length * (PLAYERS + 3), outputPending, queued, flushes, peakIn, peakOut,
                Math.max(peakPending, queued), peakWrites);
        System.out.flush();
    }

    /** 按隔离库统计表级写操作，包含事务期间的全部写，不等同于更新行数或磁盘物理写。 */
    private static long writes(Connection db) throws SQLException {
        try (var sql = db.createStatement();
             var rows = sql.executeQuery("SELECT SUM(count_write) FROM performance_schema.table_io_waits_summary_by_table"
                     + " WHERE object_schema=DATABASE()")) {
            assertTrue(rows.next());
            return rows.getLong(1);
        }
    }

    private static void reportQueue(long bucket, int observations, long total, long peak) {
        if (observations > 0) reportWindows(Long.toString(bucket));
        if (observations > 0) System.out.printf(Locale.ROOT,
                "QUEUE_SAMPLE bucket=%d count=%d sum=%d peak=%d%n", bucket, observations, total, peak);
    }

    private static void reportWindows(String phase) {
        var v = ChannelOutbox.windowStats();
        System.out.printf(Locale.ROOT, "WINDOW_TOTAL phase=%s windows=%d dense=%d expiredSenders=%d late=%d "
                        + "maxLateMs=%.3f maxBatch=%d maxReady=%d recoverySlices=%d maxFirstTurnMs=%.3f%n",
                phase, v.windows(), v.denseWindows(), v.expiredSenders(), v.lateWindows(),
                v.maxLateNanos() / 1e6, v.maxBatch(), v.maxReady(), v.recoverySlices(), v.maxWaitNanos() / 1e6);
    }

    private void report() throws InterruptedException {
        check();
        reportWindows("END");
        if (timing != null) timing.reportServer(wait, game, PLAYERS, DIVISOR);
        long frames = 0, flushes = 0, full = 0, delta = 0, written = 0, skipped = 0;
        int peakIn = 0, peakOut = 0;
        for (var peer : peers.subList(0, PLAYERS)) {
            var in = peer.input.stats();
            var out = peer.outbox.stats();
            java.util.function.Supplier<String> context = () ->
                    "Active peer " + peer.id + " baseline=" + peer.baseline + " in=" + in + " out=" + out;
            assertTrue(peer.channel.isActive(), context);
            assertEquals(ROUNDS + (LOGIN ? 1 : 0), in.processed(), context);
            assertEquals(0, in.rejected() + in.queued() + out.queued(), context);
            assertEquals((long) ROUNDS * (PLAYERS + 3) + peer.baseline, out.written(), context);
            assertFalse(out.overloaded() || in.overloaded(), context);
            peakIn = Math.max(peakIn, in.peakPackets());
            peakOut = Math.max(peakOut, out.peakPackets());
            frames += out.written() - peer.baseline;
            flushes += out.flushes() - peer.priorFlushes;
            var details = peer.getPlayer().detailSaveStats();
            full += details.full();
            delta += details.incremental();
            written += details.writtenGroups();
            skipped += details.skippedGroups();
        }
        assertEquals(saves.length, full + delta);
        assertEquals(CharacterSavePacer.fullCount(PLAYERS, PASSES, Boolean.getBoolean("maple.fullOnly")), full);
        if (PASSES > 2 && !Boolean.getBoolean("maple.fullOnly")) assertTrue(delta > 0 && skipped > 0);
        for (var peer : peers.subList(PLAYERS, peers.size())) {
            assertTrue(peer.outbox.stats().overloaded() && !peer.channel.isActive(),
                    () -> "Slow peer " + peer.id + " out=" + peer.outbox.stats());
        }
        long overlap = Arrays.stream(completed).filter(t -> t >= first.get() && t <= last.get()).count();
        assertTrue(overlap > 0);
        System.out.printf(Locale.ROOT, "SAVE_TIMING lanes=%d %s %s%n", LANES,
                percentiles("admission", admission.clone()), percentiles("borrow", borrow.clone()));
        for (int pass = 0; pass < PASSES; pass++) {
            int from = pass * PLAYERS, end = from + PLAYERS;
            long opened = Arrays.stream(began, from, end).min().orElseThrow();
            long finished = Arrays.stream(completed, from, end).max().orElseThrow();
            System.out.printf(Locale.ROOT, "SAVE_ROUND round=%d firstStartMs=%.3f lastEndMs=%.3f durationMs=%.3f %s %s %s%n",
                    pass + 1, (opened - start) / 1e6, (finished - start) / 1e6, (finished - opened) / 1e6,
                    percentiles("admission", Arrays.copyOfRange(admission, from, end)),
                    percentiles("borrow", Arrays.copyOfRange(borrow, from, end)),
                    percentiles("save", Arrays.copyOfRange(saves, from, end)));
        }
        long endOfSaves = Arrays.stream(completed).max().orElseThrow();
        System.out.printf(Locale.ROOT, "SAVE_DEADLINE total=%d overlap=%d remainingMs=%.3f plannedRemainingMs=%.3f%n",
                saves.length, overlap, (last.get() - endOfSaves) / 1e6, (start + WINDOW - endOfSaves) / 1e6);
        if (ROUNDS >= 1800 && PASSES == 31 && !Boolean.getBoolean("maple.fullOnly")) {
            assertEquals(saves.length, overlap, "Save deadline missed");
            assertTrue(endOfSaves - start <= WINDOW, "Planned save window exceeded");
        }
        long duration = last.get() - first.get();
        if (ROUNDS > 1800) assertTrue(duration > TimeUnit.MINUTES.toNanos(30));
        System.out.printf(Locale.ROOT, "SPLIT_DONE players=%d slowClosed=%d casts=%d frames=%d flushes=%d "
                        + "full=%d delta=%d writtenGroups=%d skippedGroups=%d savesDuringBattle=%d battleMs=%.2f "
                        + "peakIn=%d peakOut=%d peakPending=%d %s %s %s %s%n",
                PLAYERS, SLOW, game.length, frames, flushes, full, delta, written, skipped, overlap, duration / 1e6,
                peakIn, peakOut, peakPending, percentiles("steadyWait", Arrays.copyOfRange(wait, WARMUP * PLAYERS, wait.length)),
                percentiles("workerWait", wait), percentiles("cast", game), percentiles("save", saves));
    }

    private final class Peer extends Client {
        final int id;
        final NioSocketChannel channel;
        final ChannelOutbox outbox;
        final ChannelIngress input;
        final SplitTiming.Outbound trace;
        final ScratchLogin auth;
        boolean claimed;
        long baseline, priorFlushes;
        int requests;

        Peer(Character player, PacketProcessor processor, NioSocketChannel channel, ScratchLogin auth) {
            super(Type.CHANNEL, player.getId(), "127.0.0.1", processor, 0, 1);
            this.id = player.getId();
            this.channel = channel;
            this.auth = auth;
            if (auth == null) {
                setPlayer(player);
                setAccID(player.getAccountId());
                player.setClient(this);
            }
            trace = timing == null || id > PLAYERS ? null : timing.new Outbound();
            outbox = new ChannelOutbox(channel);
            input = new ChannelIngress(this, waitTime -> {
                if (auth == null || claimed) wait[requests * PLAYERS + id - 1] = waitTime;
            });
        }

        @Override public boolean isLoggedIn() { return auth == null || super.isLoggedIn(); }
        @Override public boolean isSessionActive() { return channel.isActive(); }
        @Override public void channelActive(ChannelHandlerContext ctx) {}
        @Override public void channelInactive(ChannelHandlerContext ctx) {
            if (!stopping && id <= PLAYERS) failure.compareAndSet(null, new IOException("Premature close " + id));
        }
        @Override public void exceptionCaught(ChannelHandlerContext ctx, Throwable problem) {
            if (!stopping && id <= PLAYERS) failure.compareAndSet(null, problem);
        }
        @Override public void sendPacket(Packet packet) {
            if (battling && trace != null && requests > 0 && !(packet instanceof ChannelOutbox.Frame)) {
                trace.observe(packet, (requests - 1) * PLAYERS + id - 1);
            }
            if (!outbox.offer(packet) && id <= PLAYERS && !stopping) {
                failure.compareAndSet(null, new AssertionError("Overloaded " + id + " " + outbox.stats()));
            }
        }
        @Override public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
            if (auth != null && !claimed) {
                auth.claim(this, id, (org.gms.net.packet.InPacket) msg);
                claimed = true;
                return;
            }
            int index = requests++ * PLAYERS + id - 1;
            long at = System.nanoTime();
            first.accumulateAndGet(at, Math::min);
            super.channelRead(ctx, msg);
            long end = System.nanoTime();
            game[index] = end - at;
            last.accumulateAndGet(end, Math::max);
        }
    }
}
