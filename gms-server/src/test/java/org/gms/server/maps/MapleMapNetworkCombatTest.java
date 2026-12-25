package org.gms.server.maps;

import io.netty.buffer.Unpooled;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.config.GameConfig;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.CharacterSaveMapper;
import org.gms.manager.ServerManager;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.net.packet.Packet;
import org.gms.net.server.channel.handlers.MovePlayerHandler;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterStats;
import org.gms.service.ConfigService;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.context.ApplicationContext;

import java.awt.Point;
import java.io.*;
import java.lang.management.ManagementFactory;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLongArray;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * 仅隔离 JVM 与专属 MySQL 8。移动内容、怪物受伤和广播包走游戏代码。
 * 自定义测试帧在本机 TCP 上定界，省略账号登录、会话加密、技能校验与怪物死亡。
 */
@EnabledIfSystemProperty(named = "maple.network.combat", matches = "true")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PASSWORD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_DATADIR", matches = ".+")
@org.junit.jupiter.api.extension.ExtendWith(org.gms.support.OfflineGameContext.class)
class MapleMapNetworkCombatTest {
    private static final int PLAYERS = 1000, WORKERS = 4, HP = 10_000_000;
    private static final int TIMEOUT_MS = 60_000;

    @Test
    @Timeout(value = 4, unit = TimeUnit.MINUTES)
    void thousandClientsMoveAndFightDuringMapperTransactions() throws Exception {
        int rounds = Integer.parseInt(System.getProperty("maple.network.rounds", "1"));
        assertTrue(rounds >= 1 && rounds <= 4);
        assertNull(ServerManager.getApplicationContext(), "Use a fresh test JVM");
        // 旧版配置静态初始化依赖 Spring。仅在当前线程首次读配置时提供空配置，绝不启动游戏服。
        try (var manager = mockStatic(ServerManager.class)) {
            var context = mock(ApplicationContext.class);
            var config = mock(ConfigService.class);
            when(config.loadGameConfigs()).thenReturn(List.of());
            when(context.getBean(ConfigService.class)).thenReturn(config);
            manager.when(ServerManager::getApplicationContext).thenReturn(context);
            assertFalse(GameConfig.getServerBoolean("use_debug"));
        }
        var scene = new MapleMapBroadcastFixture(PLAYERS);
        Monster target = spawn(scene);
        var scratch = scratchDataSource();
        String catalog = "bd_map_" + UUID.randomUUID().toString().replace("-", "");
        try (var control = scratch.getConnection(); var admin = control.createStatement()) {
            verifyInstance(control);
            admin.execute("CREATE DATABASE " + catalog);
            // Connector/J 在创建 Statement 时捕获库名。管理连接只建删临时库，
            // 业务表及所有工作连接从带库名的 URL 打开。清理异常追加到首个失败上。
            try (AutoCloseable cleanup = () -> admin.execute("DROP DATABASE " + catalog);
                 var database = inCatalog(scratch, catalog);
                 var ddl = database.createStatement()) {
                ddl.execute("CREATE TABLE characters (id INT PRIMARY KEY, name VARCHAR(32) NOT NULL) ENGINE=InnoDB");
                ddl.execute("CREATE TABLE famelog (characterid INT, characterid_to INT) ENGINE=InnoDB");
                try (var insert = database.prepareStatement("INSERT INTO characters VALUES (?,?)")) {
                    for (int id = 1; id <= PLAYERS; id++) {
                        insert.setInt(1, id);
                        insert.setString(2, "actor" + id);
                        insert.addBatch();
                    }
                    insert.executeBatch();
                }
                try (var sockets = new Endpoints()) {
                    sockets.connect(scene, target);
                    var result = exercise(sockets, target, scratch, catalog, rounds);
                    int count = 0;
                    try (var rows = ddl.executeQuery("SELECT characterid,characterid_to,COUNT(*) FROM famelog "
                            + "GROUP BY characterid,characterid_to ORDER BY characterid")) {
                        while (rows.next()) {
                            assertEquals(++count, rows.getInt(1));
                            assertEquals(count % PLAYERS + 1, rows.getInt(2));
                            assertEquals(rounds, rows.getInt(3));
                        }
                    }
                    assertEquals(PLAYERS, count);
                    assertEquals(HP - (long) rounds * PLAYERS * (PLAYERS + 1) / 2, target.getHp());
                    for (Peer peer : sockets.peers) {
                        assertEquals(new Point(peer.player.getId() % 400 + rounds - 1, 40), peer.player.getPosition());
                    }
                    result.print(target.getHp());
                }
            }
        }
    }

    private static Connection inCatalog(UnpooledDataSource source, String catalog) throws Exception {
        source.setUrl(source.getUrl().replace("/?", "/" + catalog + "?"));
        var connection = source.getConnection();
        try {
            verifyInstance(connection);
            assertEquals(catalog, connection.getCatalog());
            return connection;
        } catch (Exception | Error failure) {
            try { connection.close(); } catch (Exception close) { failure.addSuppressed(close); }
            throw failure;
        }
    }

    private static UnpooledDataSource scratchDataSource() throws IOException {
        int port = Integer.parseInt(System.getenv("BD_SCRATCH_MYSQL_PORT"));
        assertTrue(port >= 1024 && port <= 65535 && port != 3306 && port != 33060);
        var path = Path.of(System.getenv("BD_SCRATCH_MYSQL_DATADIR"));
        assertTrue(path.isAbsolute());
        var real = path.toRealPath();
        var temp = Path.of(System.getProperty("java.io.tmpdir")).toRealPath();
        boolean isolated = !real.equals(temp) && real.startsWith(temp);
        for (Path part : real) isolated |= "_xy_test_temp".equalsIgnoreCase(part.toString());
        assertTrue(Files.isDirectory(real) && isolated, "Dedicated temporary MySQL data directory required");
        return new UnpooledDataSource("com.mysql.cj.jdbc.Driver", "jdbc:mysql://127.0.0.1:" + port
                + "/?connectTimeout=5000&socketTimeout=15000&rewriteBatchedStatements=true",
                "root", System.getenv("BD_SCRATCH_MYSQL_PASSWORD"));
    }

    private static void verifyInstance(Connection connection) throws Exception {
        try (var sql = connection.createStatement();
             var rows = sql.executeQuery("SELECT @@datadir,@@port,@@bind_address,VERSION()")) {
            assertTrue(rows.next());
            assertTrue(Files.isSameFile(Path.of(System.getenv("BD_SCRATCH_MYSQL_DATADIR")), Path.of(rows.getString(1))));
            assertEquals(Integer.parseInt(System.getenv("BD_SCRATCH_MYSQL_PORT")), rows.getInt(2));
            assertEquals("127.0.0.1", rows.getString(3));
            assertTrue(rows.getString(4).startsWith("8."));
        }
    }

    private static Monster spawn(MapleMapBroadcastFixture scene) {
        MonsterStats stats = new MonsterStats();
        stats.setHp(HP);
        Monster target = new Monster(100100, stats);
        target.setMap(scene.map);
        target.setPosition(new Point(20, 40));
        scene.map.addMapObject(target);
        for (var sink : scene.clients) sink.getPlayer().addVisibleMapObject(target);
        return target;
    }

    /** 先配对并校验两个端点，监听在发负载前已关闭。所有成功创建的 Socket 均纳入异常清理。 */
    private static final class Endpoints implements AutoCloseable {
        private final Peer[] peers = new Peer[PLAYERS];
        private final List<Socket> opened = new ArrayList<>(PLAYERS * 2);

        void connect(MapleMapBroadcastFixture scene, Monster target) throws IOException {
            var loopback = InetAddress.getByAddress(new byte[]{127, 0, 0, 1});
            try (var listener = new ServerSocket()) {
                listener.bind(new InetSocketAddress(loopback, 0));
                listener.setSoTimeout(3000);
                for (int i = 0; i < PLAYERS; i++) {
                    Socket remote = new Socket();
                    opened.add(remote);
                    remote.connect(listener.getLocalSocketAddress(), 3000);
                    Socket local = listener.accept();
                    opened.add(local);
                    assertEquals(remote.getLocalSocketAddress(), local.getRemoteSocketAddress());
                    local.setTcpNoDelay(true);
                    remote.setTcpNoDelay(true);
                    remote.setSoTimeout(TIMEOUT_MS);
                    local.setSoTimeout(TIMEOUT_MS);
                    peers[i] = new Peer(scene.clients[i].getPlayer(), local, remote, target.getObjectId());
                }
            }
            assertEquals(PLAYERS, Arrays.stream(peers).mapToLong(Client::getSessionId).distinct().count());
        }

        @Override public void close() throws IOException {
            IOException failure = null;
            for (var socket : opened) {
                try {
                    socket.close();
                } catch (IOException ex) {
                    if (failure == null) failure = ex;
                    else failure.addSuppressed(ex);
                }
            }
            if (failure != null) throw failure;
        }
    }

    private static final class Peer extends Client {
        private final Character player;
        private final Socket local, remote;
        private final int oid;
        private final DataInputStream commands;
        private final DataOutputStream packets;

        Peer(Character player, Socket local, Socket remote, int oid) throws IOException {
            super(Type.CHANNEL, player.getId(), "127.0.0.1", null, 0, 1);
            this.player = player;
            this.local = local;
            this.remote = remote;
            this.oid = oid;
            commands = new DataInputStream(local.getInputStream());
            packets = new DataOutputStream(new BufferedOutputStream(local.getOutputStream(), 8192));
            player.setClient(this);
        }

        @Override public Character getPlayer() { return player; }

        // 同一 TCP 连接必须串行写入，缓冲区满时会让发送线程承受真实回压。
        @Override public synchronized void sendPacket(Packet packet) {
            try {
                byte[] bytes = packet.getBytes();
                if (bytes.length < 2 || bytes.length > 64) throw new IOException("Unexpected game packet size");
                packets.writeShort(bytes.length);
                packets.write(bytes);
            } catch (IOException ex) {
                throw new UncheckedIOException(ex);
            }
        }

        private synchronized void acknowledge(int round) throws IOException {
            packets.writeShort(0);
            packets.writeInt(round);
            packets.flush();
        }

        void request(int round, AtomicLongArray sent) throws IOException {
            // 24 字节原始移动输入，随后是测试用目标 OID 和可追溯到来源角色的伤害值。
            var message = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN);
            int id = player.getId();
            message.position(9).put((byte) 1).put((byte) 0).putShort((short) (id % 400 + round)).putShort((short) 40);
            message.position(21).put((byte) 2).putShort((short) 100);
            message.order(ByteOrder.BIG_ENDIAN).putInt(oid).putInt(id);
            sent.set(round * PLAYERS + id - 1, System.nanoTime());
            remote.getOutputStream().write(message.array());
        }

        void handle(int round, Connection con, Monster target, MovePlayerHandler movement, Result metrics)
                throws Exception {
            byte[] bytes = new byte[24];
            commands.readFully(bytes);
            int targetId = commands.readInt(), damage = commands.readInt();
            int id = player.getId(), index = round * PLAYERS + id - 1;
            assertEquals(oid, targetId);
            assertEquals(id, damage);
            long start = System.nanoTime();
            var buffer = Unpooled.wrappedBuffer(bytes);
            try {
                movement.handlePacket(new ByteBufInPacket(buffer), this);
            } finally {
                buffer.release();
            }
            assertTrue(player.getMap().damageMonster(player, target, damage));
            player.getMap().broadcastMessage(PacketCreator.damageMonster(targetId, damage));
            long db = System.nanoTime();
            metrics.game[index] = db - start;
            try {
                BorrowedMapper.call(con, CharacterSaveMapper.class, mapper -> {
                    assertEquals("actor" + id, mapper.characterName(id));
                    assertEquals(1, mapper.insertFame(id, id % PLAYERS + 1));
                    return null;
                });
                con.commit();
            } catch (Exception | AssertionError ex) {
                con.rollback();
                throw ex;
            }
            metrics.database[index] = System.nanoTime() - db;
            acknowledge(round);
        }

        void receive(int rounds, Result metrics) throws IOException {
            var incoming = new DataInputStream(new BufferedInputStream(remote.getInputStream(), 8192));
            var bytes = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN);
            int[] movements = new int[PLAYERS + 1], attacks = new int[PLAYERS + 1];
            int hp = 0, replies = 0;
            for (int frame = 0; frame < rounds * (2 * PLAYERS + 1); frame++) {
                int length = incoming.readUnsignedShort();
                if (length == 0) {
                    assertEquals(replies, incoming.readInt());
                    int index = replies++ * PLAYERS + player.getId() - 1;
                    metrics.ack[index] = System.nanoTime() - metrics.sent.get(index);
                    assertTrue(metrics.ack[index] > 0);
                    continue;
                }
                if (length > bytes.capacity() || length < 6) throw new IOException("Invalid game packet size");
                incoming.readFully(bytes.array(), 0, length);
                bytes.clear().limit(length);
                int opcode = Short.toUnsignedInt(bytes.getShort());
                int id = bytes.getInt();
                if (opcode == SendOpcode.MOVE_PLAYER.getValue()) {
                    movements[id]++;
                } else if (id == oid && opcode == SendOpcode.DAMAGE_MONSTER.getValue()) {
                    bytes.get();
                    attacks[bytes.getInt()]++;
                } else if (id == oid && opcode == SendOpcode.SHOW_MONSTER_HP.getValue()) {
                    int percent = bytes.get();
                    if (percent < 1 || percent > 100) throw new IOException("Invalid HP");
                    hp++;
                } else {
                    throw new IOException("Unexpected game packet");
                }
            }
            assertEquals(-1, incoming.read());
            assertEquals(rounds, hp);
            assertEquals(rounds, replies);
            for (int id = 1; id <= PLAYERS; id++) {
                if (movements[id] != (player.getId() == id ? 0 : rounds) || attacks[id] != rounds) {
                    fail("Incomplete fanout, source " + id + " receiver " + player.getId());
                }
            }
        }
    }

    private static Result exercise(Endpoints endpoints, Monster target, UnpooledDataSource ds,
                                   String catalog, int rounds) throws Exception {
        Peer[] peers = endpoints.peers;
        var metrics = new Result(PLAYERS * rounds);
        var clients = Executors.newVirtualThreadPerTaskExecutor();
        var workers = Executors.newFixedThreadPool(WORKERS,
                Thread.ofPlatform().daemon().name("map-combat-", 0).factory());
        try {
            List<Future<Void>> readers = new ArrayList<>(PLAYERS);
            for (Peer peer : peers) readers.add(clients.submit(() -> {
                peer.receive(rounds, metrics);
                return null;
            }));
            var ready = new CountDownLatch(WORKERS);
            var go = new CountDownLatch(1);
            List<Future<Void>> handlers = new ArrayList<>(WORKERS);
            for (int n = 0; n < WORKERS; n++) {
                int first = n;
                handlers.add(workers.submit(() -> {
                    try (var connection = ds.getConnection()) {
                        verifyInstance(connection);
                        assertEquals(catalog, connection.getCatalog());
                        connection.setAutoCommit(false);
                        var movement = new MovePlayerHandler();
                        ready.countDown();
                        assertTrue(go.await(20, TimeUnit.SECONDS));
                        for (int round = 0; round < rounds; round++) {
                            for (int i = first; i < peers.length; i += WORKERS) {
                                peers[i].handle(round, connection, target, movement, metrics);
                            }
                        }
                    }
                    return null;
                }));
            }
            if (!ready.await(20, TimeUnit.SECONDS)) {
                for (var handler : handlers) if (handler.isDone()) handler.get();
                fail("Database workers not ready");
            }
            long gc = collections();
            long started = System.nanoTime();
            go.countDown();
            for (int round = 0; round < rounds; round++) {
                for (Peer peer : peers) peer.request(round, metrics.sent);
            }
            long deadline = started + TimeUnit.SECONDS.toNanos(90);
            for (var handler : handlers) handler.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
            for (Peer peer : peers) {
                peer.packets.flush();
                peer.local.shutdownOutput();
            }
            for (var reader : readers) reader.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
            metrics.elapsed = System.nanoTime() - started;
            metrics.gc = collections() - gc;
            return metrics;
        } finally {
            // 先关闭套接字，异常时解除阻塞读写；无论哪一步失败都停止本次创建的两组工作线程。
            try {
                endpoints.close();
            } finally {
                workers.shutdownNow();
                clients.shutdownNow();
                assertTrue(workers.awaitTermination(20, TimeUnit.SECONDS));
                assertTrue(clients.awaitTermination(10, TimeUnit.SECONDS));
            }
        }
    }

    private static long collections() {
        return ManagementFactory.getGarbageCollectorMXBeans().stream()
                .mapToLong(bean -> Math.max(0, bean.getCollectionCount())).sum();
    }

    private static final class Result {
        final AtomicLongArray sent;
        final long[] game, database, ack;
        long elapsed, gc;

        Result(int operations) {
            sent = new AtomicLongArray(operations);
            game = new long[operations];
            database = new long[operations];
            ack = new long[operations];
        }

        void print(long hp) {
            System.out.printf(Locale.ROOT, "MAP_COMBAT players=%d requests=%d packets=%d hp=%d "
                            + "elapsedMs=%.3f requestsPerSec=%.2f gcCount=%d %s %s %s%n",
                    PLAYERS, game.length, 2L * PLAYERS * game.length, hp, elapsed / 1e6,
                    game.length * 1e9 / elapsed, gc, percentiles("game", game),
                    percentiles("db", database), percentiles("ack", ack));
        }

        private static String percentiles(String name, long[] values) {
            Arrays.sort(values);
            assertTrue(values[0] > 0);
            return String.format(Locale.ROOT, "%sP50us=%.2f %sP95us=%.2f %sP99us=%.2f",
                    name, values[values.length / 2 - 1] / 1e3, name, values[values.length * 95 / 100 - 1] / 1e3,
                    name, values[values.length * 99 / 100 - 1] / 1e3);
        }
    }
}
