package org.gms.server.maps;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.codec.ByteToMessageDecoder;
import org.apache.ibatis.datasource.pooled.PooledDataSource;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.manager.ServerManager;
import org.gms.net.PacketProcessor;
import org.gms.net.netty.ChannelIngress;
import org.gms.net.netty.ChannelOutbox;
import org.gms.net.opcodes.RecvOpcode;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.Packet;
import org.gms.net.server.Server;
import org.gms.net.server.channel.handlers.MagicDamageHandler;
import org.gms.net.server.channel.handlers.MovePlayerHandler;
import org.gms.service.HexaMatrixService;
import org.gms.support.OfflineGameContext;
import org.gms.util.DatabaseConnection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.atomic.AtomicReference;

import static org.gms.server.maps.MapleMapSustainedCombatTest.Metrics.percentiles;
import static org.gms.server.maps.MapleMapSustainedCombatTest.assign;
import static org.gms.server.maps.MapleMapSustainedCombatTest.waitFor;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 仅在隔离 JVM 内模拟已完成选角的会话。真实 TCP、双向 083、入站调度、战斗与角色存档。 */
@ExtendWith(OfflineGameContext.class)
@EnabledIfSystemProperty(named = "maple.encrypted", matches = "true")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_DATADIR", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PASSWORD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
class MapleMapEncryptedCombatTest {
    private static final int PLAYERS = Integer.getInteger("maple.active", 1000);
    private static final int ROUNDS = Integer.getInteger("maple.rounds", 8);
    private static final int SECONDS = Integer.getInteger("maple.seconds", 120);
    private static final int SLOW = Integer.getInteger("maple.slow", 5);
    private static final int LANES = 4, SAVES = 2;
    // 旧模式用于复现同 JVM 中 1000 个压测端与服务端竞争同一虚拟线程调度器的影响。
    private static final boolean SHARED = Boolean.getBoolean("maple.sharedReaders");
    private static final int PER_CLIENT = ROUNDS * (2 * (PLAYERS - 1) + 4);

    @Test @Timeout(value = 10, unit = TimeUnit.MINUTES)
    void encryptedCombatAndFullSaves() throws Exception {
        assertTrue(PLAYERS >= 8 && PLAYERS <= 1000 && PLAYERS % LANES == 0);
        assertTrue(SLOW >= 0 && SLOW <= 10 && ROUNDS >= 2 && ROUNDS <= 16 && SECONDS >= 2 && SECONDS <= 240);
        assertNull(ServerManager.getApplicationContext());
        var scene = new MapleMapBroadcastFixture(PLAYERS + SLOW);
        var ds = MapleMapNetworkCombatTest.scratchDataSource();
        String schema = "bd_wire_" + UUID.randomUUID().toString().replace("-", "");
        try (var control = ds.getConnection(); var admin = control.createStatement()) {
            MapleMapNetworkCombatTest.verifyInstance(control);
            admin.execute("CREATE DATABASE " + schema);
            try (AutoCloseable cleanup = () -> admin.execute("DROP DATABASE " + schema);
                 var db = MapleMapNetworkCombatTest.inCatalog(ds, schema)) {
                MapleMapSustainedCombatTest.populate(db, scene);
                var pool = new PooledDataSource(ds);
                pool.setPoolMaximumActiveConnections(LANES * 2 + 2);
                pool.setPoolMaximumIdleConnections(LANES * 2 + 2);
                pool.setPoolMaximumCheckoutTime(180000);
                try (var skills = new EncryptedSkillScene(scene); var run = new Run(skills)) {
                    for (int i = 0; i < PLAYERS; i++) skills.prepare(scene.clients[i].getPlayer());
                    var extra = EncryptedSaveFixture.populate(db, scene, PLAYERS, pool);
                    run.open(scene);
                    run.exercise(scene, pool, schema, extra);
                    skills.verifyEnd(PLAYERS, ROUNDS);
                    MapleMapSustainedCombatTest.verifySaved(db, true);
                    extra.verify(db);
                    run.report();
                } finally {
                    pool.forceCloseAll();
                    for (int id = 1; id <= PLAYERS; id++) HexaMatrixService.clearCache(id);
                }
            }
        }
    }

    private static final class Run implements AutoCloseable {
        final EncryptedSkillScene skills;
        final NioEventLoopGroup loop = new NioEventLoopGroup(LANES);
        final NioEventLoopGroup readers = SHARED ? null : new NioEventLoopGroup(LANES);
        final List<Peer> peers = new ArrayList<>();
        final AtomicReference<Throwable> failure = new AtomicReference<>();
        final int count = PLAYERS * ROUNDS;
        final long window = TimeUnit.SECONDS.toNanos(SECONDS);
        final AtomicLongArray sent = new AtomicLongArray(count);
        final AtomicLong firstCast = new AtomicLong(Long.MAX_VALUE), lastCast = new AtomicLong();
        final AtomicLong lastReceipt = new AtomicLong(), lastSave = new AtomicLong();
        final ConcurrentLinkedQueue<Long> lag = new ConcurrentLinkedQueue<>();
        final long[] wait = new long[count * 2], game = new long[count], dispatch = new long[count];
        final long[] reply = new long[count], save = new long[PLAYERS * SAVES], saveEnd = new long[save.length];
        long start, sampled;

        Run(EncryptedSkillScene skills) { this.skills = skills; }

        void check() {
            if (failure.get() != null) throw new AssertionError("Asynchronous failure", failure.get());
        }

        void open(MapleMapBroadcastFixture scene) throws Exception {
            var ctor = PacketProcessor.class.getDeclaredConstructor();
            ctor.setAccessible(true);
            var processor = ctor.newInstance();
            processor.registerHandler(RecvOpcode.MOVE_PLAYER, new MovePlayerHandler());
            processor.registerHandler(RecvOpcode.MAGIC_ATTACK, new MagicDamageHandler());
            try (var listener = ServerSocketChannel.open()) {
                listener.bind(new InetSocketAddress("127.0.0.1", 0));
                for (int i = 0; i < scene.clients.length; i++) {
                    var peer = new Peer(this, scene.clients[i].getPlayer(), processor);
                    peers.add(peer);
                    if (i >= PLAYERS) peer.remote.setReceiveBufferSize(1024);
                    peer.remote.setTcpNoDelay(true);
                    peer.remote.setSoTimeout(90000);
                    peer.remote.connect(listener.getLocalAddress(), 5000);
                    var local = listener.accept();
                    peer.channel = new NioSocketChannel(local);
                    assertEquals(peer.remote.getLocalSocketAddress(), local.getRemoteAddress());
                    peer.channel.config().setTcpNoDelay(true);
                    if (i >= PLAYERS) peer.channel.config().setSendBufferSize(1024);
                    var hello = new Encrypted083Peer.Handshake();
                    peer.outbox = new ChannelOutbox(peer.channel);
                    peer.channel.pipeline().addLast(hello.codec(), peer.outbox, peer.ingress);
                    loop.register(peer.channel).sync();
                    hello.hello(peer.channel, peer);
                    peer.wire = new Encrypted083Peer(peer.remote);
                    // 握手之后才发游戏包，握手读取器不会提前缓冲后续帧。
                    if (!SHARED && i < PLAYERS) peer.attachReader();
                }
            }
        }

        @Override public void close() throws Exception {
            for (var peer : peers) {
                if (peer.channel != null) peer.channel.close();
                if (peer.reader != null) peer.reader.close();
                try { peer.remote.close(); } catch (IOException ignored) {}
            }
            if (readers != null) readers.shutdownGracefully(0, 10, TimeUnit.SECONDS).sync();
            loop.shutdownGracefully(0, 10, TimeUnit.SECONDS).sync();
        }

        void exercise(MapleMapBroadcastFixture scene, PooledDataSource pool, String schema,
                      EncryptedSaveFixture extra) throws Exception {
            var ready = new CountDownLatch(LANES);
            var go = new CountDownLatch(1);
            var clients = Executors.newVirtualThreadPerTaskExecutor();
            var workers = Executors.newScheduledThreadPool(LANES + 1);
            List<Future<?>> tasks = new ArrayList<>();
            List<Future<?>> probes = new ArrayList<>();
            try {
                for (var peer : peers.subList(0, PLAYERS)) {
                    if (!SHARED) {
                        tasks.add(peer.done);
                        continue;
                    }
                    tasks.add(clients.submit(() -> {
                        try {
                            peer.receive();
                            lastReceipt.accumulateAndGet(System.nanoTime(), Math::max);
                        } catch (Throwable problem) {
                            failure.compareAndSet(null, problem);
                        }
                    }));
                }
                for (int i = 0; i < LANES; i++) {
                    int lane = i;
                    tasks.add(workers.submit(() -> {
                        try (var db = mockStatic(DatabaseConnection.class); var server = mockStatic(Server.class)) {
                            var offline = mock(Server.class);
                            server.when(Server::getInstance).thenReturn(offline);
                            db.when(DatabaseConnection::getConnection).thenAnswer(c -> pool.getConnection());
                            try (var connection = pool.getConnection()) {
                                MapleMapNetworkCombatTest.verifyInstance(connection);
                                assertEquals(schema, connection.getCatalog());
                            }
                            ready.countDown();
                            go.await();
                            for (int n = lane; n < save.length; n += LANES) {
                                waitFor(start + window * n / save.length);
                                var player = peers.get(n % PLAYERS).getPlayer();
                                int cycle = n / PLAYERS + 1;
                                assign(player, "dataString", "cycle" + cycle);
                                HexaMatrixService.getSkills(player.getId()).get(0).setSkillLevel(cycle + 1);
                                extra.dirty(player, cycle);
                                long before = System.nanoTime();
                                assertTrue(player.saveCharToDB(true, null), "Character " + player.getId());
                                saveEnd[n] = System.nanoTime();
                                save[n] = saveEnd[n] - before;
                                lastSave.accumulateAndGet(saveEnd[n], Math::max);
                            }
                        } catch (Throwable problem) {
                            failure.compareAndSet(null, problem);
                        }
                    }));
                }
                for (int sec = 0; sec < 60 && !ready.await(1, TimeUnit.SECONDS); sec++) check();
                assertEquals(0, ready.getCount());
                for (var executor : loop) {
                    var previous = new AtomicLong(System.nanoTime());
                    probes.add(executor.scheduleWithFixedDelay(() -> {
                        long now = System.nanoTime();
                        lag.add(Math.max(1, now - previous.getAndSet(now) - TimeUnit.MILLISECONDS.toNanos(100)));
                    }, 100, 100, TimeUnit.MILLISECONDS));
                }
                workers.scheduleWithFixedDelay(() -> {
                    try {
                        scene.map.runCharacterStatUpdate();
                    } catch (Throwable problem) {
                        failure.compareAndSet(null, problem);
                    }
                }, 200, 200, TimeUnit.MILLISECONDS);
                start = System.nanoTime();
                go.countDown();
                for (int n = 0; n < count; n++) {
                    check();
                    waitFor(start + window * n / count);
                    peers.get(n % PLAYERS).send(n / PLAYERS);
                    if (n % 100 == 0) {
                        long pending = 0;
                        for (var peer : peers.subList(0, PLAYERS)) pending += peer.outbox.stats().queued();
                        sampled = Math.max(sampled, pending);
                    }
                }
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(PLAYERS < 50 ? 8 : 150);
                while (tasks.stream().anyMatch(task -> !task.isDone())
                        || peers.subList(0, PLAYERS).stream().anyMatch(p -> p.ingress.stats().queued() != 0)) {
                    check();
                    if (System.nanoTime() > deadline) {
                        var first = peers.get(0);
                        fail("Unfinished " + tasks.stream().filter(task -> !task.isDone()).count()
                                + " tasks, peer 1 " + first.ingress.stats() + " " + first.outbox.stats()
                                + " frames expected " + PER_CLIENT);
                    }
                    Thread.sleep(20);
                }
                for (var task : tasks) task.get();
                check();
            } finally {
                probes.forEach(task -> task.cancel(false));
                workers.shutdownNow();
                clients.shutdownNow();
                if (tasks.stream().anyMatch(task -> !task.isDone())) {
                    for (var peer : peers) peer.remote.close();
                }
                assertTrue(workers.awaitTermination(25, TimeUnit.SECONDS));
                assertTrue(clients.awaitTermination(25, TimeUnit.SECONDS));
            }
        }

        void report() {
            check();
            int peakIn = 0, peakOut = 0, peakBytes = 0;
            long writes = 0;
            for (var peer : peers.subList(0, PLAYERS)) {
                int id = peer.getPlayer().getId();
                assertEquals(id % 101 + ROUNDS - 1, peer.getPlayer().getPosition().x);
                var in = peer.ingress.stats();
                var out = peer.outbox.stats();
                assertFalse(in.overloaded() || out.overloaded() || in.stopped());
                assertEquals(0, in.queued() + out.queued());
                assertEquals(0, in.rejected());
                assertEquals(2 * ROUNDS, in.processed());
                assertEquals(PER_CLIENT, out.written());
                peakIn = Math.max(peakIn, in.peakPackets());
                peakOut = Math.max(peakOut, out.peakPackets());
                peakBytes = Math.max(peakBytes, out.peakBytes());
                writes += out.written();
            }
            for (var peer : peers.subList(PLAYERS, peers.size())) {
                assertTrue(peer.outbox.stats().overloaded() && !peer.channel.isActive(), "Slow reader still active");
            }
            long overlap = Arrays.stream(saveEnd).filter(t -> t >= firstCast.get() && t <= lastCast.get()).count();
            assertTrue(overlap > 0, "No saves completed during combat");
            System.out.printf(Locale.ROOT, "WIRE083 readers=%s readerThreads=%d players=%d slowClosed=%d seconds=%d rounds=%d inputs=%d "
                    + "casts=%d frames=%d saves=%d savesDuringBattle=%d battleMs=%.2f receiptEndMs=%.2f saveEndMs=%.2f "
                    + "peakIn=%d peakOut=%d peakBytes=%d sampledQueued=%d %s %s %s %s %s %s%n",
                    SHARED ? "shared" : "nio", SHARED ? 0 : LANES, PLAYERS, SLOW, SECONDS, ROUNDS,
                    count * 2, count, writes, save.length, overlap,
                    (lastCast.get() - firstCast.get()) / 1e6, (lastReceipt.get() - start) / 1e6,
                    (lastSave.get() - start) / 1e6, peakIn, peakOut, peakBytes, sampled,
                    percentiles("eventLoopLag", lag.stream().mapToLong(Long::longValue).toArray()),
                    percentiles("workerWait", wait), percentiles("dispatch", dispatch),
                    percentiles("cast", game), percentiles("hpReply", reply), percentiles("save", save));
        }
    }

    private static final class Peer extends Client {
        final Socket remote;
        final CompletableFuture<Void> done = new CompletableFuture<>();
        final int[] moves = new int[PLAYERS + 1], attacks = new int[PLAYERS + 1];
        int stats, hp, targets, frames;
        NioSocketChannel reader;
        final Run run;
        final ChannelIngress ingress;
        final int id;
        NioSocketChannel channel;
        ChannelOutbox outbox;
        Encrypted083Peer wire;
        int requests;

        Peer(Run run, Character player, PacketProcessor processor) throws IOException {
            super(Type.CHANNEL, player.getId(), "127.0.0.1", processor, 0, 1);
            remote = SHARED ? new Socket() : SocketChannel.open().socket();
            this.run = run;
            id = player.getId();
            setPlayer(player);
            setAccID(player.getAccountId());
            player.setClient(this);
            ingress = new ChannelIngress(this, nanos -> run.wait[requests * PLAYERS + id - 1] = nanos);
        }

        // 压测从已选角色开始，不创建全局世界、登录账本和定时器。
        @Override public boolean isLoggedIn() { return true; }
        @Override public void channelActive(ChannelHandlerContext ctx) {}
        @Override public void channelInactive(ChannelHandlerContext ctx) {}
        @Override public void exceptionCaught(ChannelHandlerContext ctx, Throwable problem) {
            if (id <= PLAYERS) run.failure.compareAndSet(null, problem);
        }

        @Override public void sendPacket(Packet packet) {
            if (!outbox.offer(packet) && id <= PLAYERS) {
                run.failure.compareAndSet(null, new AssertionError("Active sender disconnected " + id));
            }
        }

        @Override public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
            assertFalse(ctx.executor().inEventLoop());
            boolean cast = (requests & 1) != 0;
            int index = requests / 2 * PLAYERS + id - 1;
            var packet = (InPacket) msg;
            int position = packet.getPosition();
            assertEquals((cast ? RecvOpcode.MAGIC_ATTACK : RecvOpcode.MOVE_PLAYER).getValue(), (int) packet.readShort());
            packet.seek(position);
            requests++;
            long before = System.nanoTime();
            if (cast) {
                run.firstCast.accumulateAndGet(before, Math::min);
                run.dispatch[index] = before - run.sent.get(index);
            }
            super.channelRead(ctx, msg);
            if (cast) {
                long end = System.nanoTime();
                run.game[index] = end - before;
                run.lastCast.accumulateAndGet(end, Math::max);
            }
        }

        void attachReader() throws Exception {
            reader = new NioSocketChannel(remote.getChannel());
            reader.pipeline().addLast(new ByteToMessageDecoder() {
                @Override protected void decode(ChannelHandlerContext ctx, ByteBuf input, List<Object> ignored)
                        throws IOException {
                    byte[] plain = wire.tryReceive(input);
                    if (plain == null) return;
                    accept(plain);
                    if (++frames == PER_CLIENT) {
                        verify();
                        run.lastReceipt.accumulateAndGet(System.nanoTime(), Math::max);
                        done.complete(null);
                    } else if (frames > PER_CLIENT) {
                        throw new IOException("Unexpected trailing frame");
                    }
                }

                @Override public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
                    run.failure.compareAndSet(null, cause);
                    ctx.close();
                }

                @Override public void channelInactive(ChannelHandlerContext ctx) throws Exception {
                    super.channelInactive(ctx);
                    if (!done.isDone()) run.failure.compareAndSet(null, new IOException("Early disconnect " + id));
                }
            });
            run.readers.register(reader).sync();
        }

        private void transmit(byte[] packet) throws IOException {
            if (SHARED) wire.send(packet);
            else reader.writeAndFlush(wire.encode(packet)).addListener(sent -> {
                if (!sent.isSuccess()) run.failure.compareAndSet(null, sent.cause());
            });
        }

        void send(int round) throws IOException {
            var motion = ByteBuffer.allocate(26).order(ByteOrder.LITTLE_ENDIAN);
            motion.putShort((short) RecvOpcode.MOVE_PLAYER.getValue());
            motion.position(11).put((byte) 1).put((byte) 0).putShort((short) (id % 101 + round)).putShort((short) 40);
            motion.position(23).put((byte) 2).putShort((short) 100);
            transmit(motion.array());
            var attack = run.skills.request(id, round);
            run.sent.set(round * PLAYERS + id - 1, System.nanoTime());
            transmit(attack);
        }

        void receive() throws IOException {
            for (int n = 0; n < PER_CLIENT; n++) accept(wire.receiveReusable());
            verify();
        }

        private void accept(byte[] bytes) throws IOException {
            var packet = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            int opcode = Short.toUnsignedInt(packet.getShort());
            if (opcode == SendOpcode.MOVE_PLAYER.getValue()) {
                int actor = packet.getInt();
                if (moves[actor]++ != attacks[actor]) throw new AssertionError("Movement order");
            } else if (opcode == SendOpcode.MAGIC_ATTACK.getValue()) {
                int actor = packet.getInt();
                if (moves[actor] != attacks[actor] + 1) throw new AssertionError("Attack order");
                run.skills.verifyAttack(bytes, actor, attacks[actor]++);
            } else if (opcode == SendOpcode.STAT_CHANGED.getValue()) {
                run.skills.verifyStats(bytes, id, stats++);
            } else if (opcode == SendOpcode.SHOW_MONSTER_HP.getValue()) {
                targets |= run.skills.verifyHp(packet.getInt(), Byte.toUnsignedInt(packet.get()));
                if (++hp % 3 == 0) {
                    assertEquals(7, targets);
                    targets = 0;
                    int index = (hp / 3 - 1) * PLAYERS + id - 1;
                    run.reply[index] = System.nanoTime() - run.sent.get(index);
                }
            } else {
                throw new IOException("Unexpected opcode " + opcode + " for actor " + id);
            }
        }

        private void verify() {
            assertEquals(ROUNDS, stats);
            assertEquals(ROUNDS * 3, hp);
            for (int actor = 1; actor <= PLAYERS; actor++) {
                int expected = actor == id ? 0 : ROUNDS;
                if (moves[actor] != expected || attacks[actor] != expected) {
                    fail("Missing broadcast from " + actor + " to " + id);
                }
            }
        }
    }
}
