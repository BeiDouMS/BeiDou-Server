package org.gms.server.maps;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.codec.FixedLengthFrameDecoder;
import io.netty.handler.codec.MessageToByteEncoder;
import org.apache.ibatis.datasource.pooled.PooledDataSource;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.gms.client.BuddyList;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.MonsterBook;
import org.gms.client.QuestStatus;
import org.gms.client.Skill;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.keybind.KeyBinding;
import org.gms.manager.ServerManager;
import org.gms.model.pojo.SkillEntry;
import org.gms.net.netty.ChannelOutbox;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.net.packet.Packet;
import org.gms.net.server.Server;
import org.gms.net.server.channel.handlers.MovePlayerHandler;
import org.gms.provider.DataProvider;
import org.gms.provider.DataProviderFactory;
import org.gms.server.ItemInformationProvider;
import org.gms.server.life.Monster;
import org.gms.server.quest.Quest;
import org.gms.service.CharacterSaveScratchMysqlTest;
import org.gms.service.MonsterBookService;
import org.gms.support.OfflineGameContext;
import org.gms.util.DatabaseConnection;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.context.ApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.awt.Point;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.ServerSocketChannel;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 独立 JVM，实际 TCP、频道发送队列、战斗和 Character.saveCharToDB。仅用临时 MySQL。 */
@ExtendWith(OfflineGameContext.class)
@EnabledIfSystemProperty(named = "maple.sustained", matches = "true")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_DATADIR", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PASSWORD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "BD_SCRATCH_MYSQL_PORT", matches = "[1-9][0-9]{3,4}")
class MapleMapSustainedCombatTest {
    private static final int PLAYERS = Integer.getInteger("maple.active", 1000);
    private static final int ROUNDS = Integer.getInteger("maple.rounds", 8);
    private static final int SECONDS = Integer.getInteger("maple.seconds", 60);
    private static final int SLOW = Integer.getInteger("maple.slow", 5);
    private static final int SAVES = 2;
    private static final int LANES = 4;
    private static final int TIMEOUT_MS = 150000;
    private static final int HP = 10_000_000;

    @Test @Timeout(value = 6, unit = TimeUnit.MINUTES)
    void combatWithFullCharacterSaves() throws Exception {
        assertTrue(PLAYERS >= 8 && PLAYERS <= 1000 && PLAYERS % LANES == 0);
        assertTrue(SLOW >= 0 && SLOW <= 10 && ROUNDS >= 1 && ROUNDS <= 16 && SECONDS >= 1 && SECONDS <= 120);
        assertNull(ServerManager.getApplicationContext());
        var scene = new MapleMapBroadcastFixture(PLAYERS + SLOW);
        var monster = MapleMapNetworkCombatTest.spawn(scene);
        UnpooledDataSource ds = MapleMapNetworkCombatTest.scratchDataSource();
        String schema = "bd_sustain_" + UUID.randomUUID().toString().replace("-", "");
        try (var control = ds.getConnection(); var admin = control.createStatement()) {
            MapleMapNetworkCombatTest.verifyInstance(control);
            admin.execute("CREATE DATABASE " + schema);
            try (AutoCloseable cleanup = () -> admin.execute("DROP DATABASE " + schema);
                 var db = MapleMapNetworkCombatTest.inCatalog(ds, schema)) {
                assertEquals(schema, db.getCatalog());
                populate(db, scene);
                var pool = new PooledDataSource(ds);
                pool.setPoolMaximumActiveConnections(LANES);
                pool.setPoolMaximumCheckoutTime(TIMEOUT_MS);
                try (var sockets = new Endpoints()) {
                    sockets.open(scene, monster);
                    var result = exercise(sockets, monster, pool, schema);
                    assertEquals(HP - (long) ROUNDS * PLAYERS * (PLAYERS + 1) / 2, monster.getHp());
                    verifySaved(db, false);
                    result.print(sockets, monster.getHp());
                } finally {
                    pool.forceCloseAll();
                    for (int id = 1; id <= PLAYERS; id++) org.gms.service.HexaMatrixService.clearCache(id);
                }
            }
        }
    }

    static void assign(Character player, String field, Object value) throws Exception {
        var member = Character.class.getDeclaredField(field);
        member.setAccessible(true);
        member.set(player, value);
    }

    @SuppressWarnings("unchecked")
    private static <K,V> Map<K,V> contents(Object owner, String field) throws Exception {
        var member = owner.getClass().getDeclaredField(field);
        member.setAccessible(true);
        return (Map<K,V>) member.get(owner);
    }

    static void populate(Connection db, MapleMapBroadcastFixture scene) throws Exception {
        CharacterSaveScratchMysqlTest.setup(db);
        for (String script : List.of("V1.0.0__create_accounts", "V1.11.38__hexa", "V1.12.109__equipment_instance", "V1.12.110__equipment_listing",
                "V1.12.118__android_appearance", "V1.12.119__android_listing_appearance",
                "V1.0.2__create_area_info", "V1.0.5__create_buddies", "V1.0.10__create_eventstats",
                "V1.0.19__create_keymap", "V1.0.23__create_monster", "V1.0.34__create_quickslotkeymapped",
                "V1.0.39__create_savedlocations", "V1.0.43__create_skill", "V1.0.46__create_trocklocations",
                "V1.8.7__add_buddies_characterid_index", "V1.11.4__add_keymap_characterid_index",
                "V1.12.114__character_save_indexes")) {
            var ddl = new ResourceDatabasePopulator(new ClassPathResource("db/migration/" + script + ".sql"));
            ddl.setCommentPrefixes("--", "#");
            ddl.populate(db);
        }
        // 联测从精简建库开始，确保按角色清理明细也具备正式表的索引。
        try (var sql = db.createStatement();
             var rows = sql.executeQuery("""
                     SELECT COUNT(DISTINCT table_name) FROM information_schema.statistics
                     WHERE table_schema=DATABASE() AND seq_in_index=1 AND is_visible='YES'
                       AND ((table_name IN ('keymap','buddies','skillmacros','savedlocations','trocklocations',
                                           'queststatus','questprogress','medalmaps') AND column_name='characterid')
                         OR (table_name='area_info' AND column_name='charid'))
                     """)) {
            assertTrue(rows.next());
            assertEquals(9, rows.getInt(1));
        }
        Quest quest;
        try (var templates = mockStatic(DataProviderFactory.class)) {
            var empty = mock(DataProvider.class);
            templates.when(() -> DataProviderFactory.getDataProvider(any())).thenReturn(empty);
            quest = mock(Quest.class, withSettings().stubOnly());
        }
        when(quest.getId()).thenReturn((short) 1001);
        var status = mock(QuestStatus.class, withSettings().stubOnly());
        when(status.getQuest()).thenReturn(quest);
        when(status.getStatus()).thenReturn(QuestStatus.Status.COMPLETED);
        when(status.getProgress()).thenReturn(Map.of(10, "002"));
        when(status.getMedalMaps()).thenReturn(List.of(100000000));
        var skill = mock(Skill.class);
        when(skill.getId()).thenReturn(1001004);
        try (var manager = mockStatic(ServerManager.class);
             var provider = mockStatic(ItemInformationProvider.class);
             var insert = db.prepareStatement("INSERT INTO characters (id,accountid,name) VALUES (?,?,?)")) {
            var info = mock(ItemInformationProvider.class);
            provider.when(ItemInformationProvider::getInstance).thenReturn(info);
            var context = mock(ApplicationContext.class);
            when(context.getBean(MonsterBookService.class)).thenReturn(mock(MonsterBookService.class));
            manager.when(ServerManager::getApplicationContext).thenReturn(context);
            Class.forName(Server.class.getName());
            for (int id = 1; id <= PLAYERS; id++) {
                Character player = scene.clients[id - 1].getPlayer();
                String name = "actor" + id;
                assign(player, "loggedIn", true);
                assign(player, "lastExpGainTime", 1700000000000L);
                assign(player, "name", name);
                player.getTrockMaps().add(100000000);
                player.getTrockMaps().addAll(java.util.Collections.nCopies(4, org.gms.constants.id.MapId.NONE));
                player.getVipTrockMaps().addAll(java.util.Collections.nCopies(10, org.gms.constants.id.MapId.NONE));
                assign(player, "accountId", id);
                assign(player, "dataString", "test");
                assign(player, "buddylist", new BuddyList(20));
                var book = new MonsterBook(id);
                contents(book, "cards").put(2380000, 1);
                assign(player, "monsterBook", book);
                contents(player, "area_info").put((short) 25, name);
                contents(player, "quests").put((short) 1001, status);
                contents(player, "skills").put(skill, new SkillEntry((byte) 1, 5, -1));
                for (int key = 1; key <= 8; key++) player.changeKeybinding(key, new KeyBinding(4, key));
                for (int slot = 1; slot <= 4; slot++) {
                    player.getInventory(InventoryType.EQUIP).addItemFromDB(new Equip(1000000 + slot, (short) slot));
                    player.getInventory(InventoryType.USE).addItemFromDB(new Item(2000000 + slot, (short) slot, (short) 5));
                }
                insert.setInt(1, id);
                insert.setInt(2, id);
                insert.setString(3, name);
                insert.addBatch();
            }
            insert.executeBatch();
            try (var sql = db.createStatement()) {
                sql.executeUpdate("INSERT INTO hexaskills (charid,skillid,slv) SELECT id,1141500,1 FROM characters");
            }
        }
    }

    static void verifySaved(Connection db, boolean extended) throws Exception {
        verifySaved(db, extended, SAVES);
    }

    static void verifySaved(Connection db, boolean extended, int saves) throws Exception {
        try (var sql = db.createStatement()) {
            for (String check : List.of(
                    "hexaskills WHERE skillid=1141500 AND slv=" + (SAVES + 1) + " GROUP BY charid HAVING COUNT(*)=1",
                    "characters WHERE dataString = 'cycle2'",
                    "inventoryitems WHERE type=1 GROUP BY characterid HAVING COUNT(*)=" + (extended ? 10 : 8),
                    "bd_equipment_instance WHERE inventory_item_id IS NOT NULL GROUP BY store_owner HAVING COUNT(*)=" + (extended ? 5 : 4),
                    "bd_item_container_version WHERE store_type=1 AND revision=" + saves,
                    "inventoryequipment e JOIN inventoryitems i USING(inventoryitemid) GROUP BY i.characterid HAVING COUNT(*)=" + (extended ? 5 : 4),
                    "trocklocations WHERE mapid=100000000 AND vip=0",
                    "keymap GROUP BY characterid HAVING COUNT(*)=8",
                    extended ? "skills GROUP BY characterid HAVING COUNT(*)=2" : "skills", "monsterbook",
                    "area_info WHERE area=25", "queststatus s JOIN questprogress p USING(queststatusid)"
                            + " JOIN medalmaps m USING(queststatusid) WHERE s.quest=1001 AND p.progressid=10")) {
                try (var rows = sql.executeQuery("SELECT COUNT(*) FROM (SELECT 1 FROM " + check + ") verified")) {
                    assertTrue(rows.next());
                    assertEquals(PLAYERS, rows.getInt(1), check);
                }
            }
        }
    }
    private record Input(Peer peer, byte[] message, int round, long arrived) {}

    private static final class Endpoints implements AutoCloseable {
        final NioEventLoopGroup loop = new NioEventLoopGroup(LANES);
        final List<Peer> peers = new ArrayList<>();
        final List<ArrayBlockingQueue<Input>> work = new ArrayList<>();

        void open(MapleMapBroadcastFixture scene, Monster monster) throws Exception {
            for (int n = 0; n < LANES; n++) work.add(new ArrayBlockingQueue<>(PLAYERS));
            try (var listener = ServerSocketChannel.open()) {
                var address = new InetSocketAddress("127.0.0.1", 0);
                listener.bind(address);
                for (int i = 0; i < scene.clients.length; i++) {
                    var peer = new Peer(scene.clients[i].getPlayer(), monster.getObjectId());
                    peers.add(peer);
                    boolean slow = i >= PLAYERS;
                    if (slow) peer.remote.setReceiveBufferSize(1024);
                    peer.remote.setTcpNoDelay(true);
                    peer.remote.setSoTimeout(TIMEOUT_MS);
                    peer.remote.connect(listener.getLocalAddress(), 5000);
                    var local = listener.accept();
                    peer.channel = new NioSocketChannel(local);
                    assertEquals(peer.remote.getLocalSocketAddress(), local.getRemoteAddress());
                    peer.channel.config().setTcpNoDelay(true);
                    if (slow) peer.channel.config().setSendBufferSize(1024);
                    peer.attach(work.get(i % LANES));
                    loop.register(peer.channel).sync();
                }
            }
        }

        @Override public void close() throws Exception {
            try {
                for (Peer peer : peers) {
                    if (peer.channel != null) peer.channel.close();
                    try { peer.remote.close(); } catch (IOException ignored) {}
                }
            } finally {
                loop.shutdownGracefully(0, 10, TimeUnit.SECONDS).sync();
            }
        }
    }

    private static final class Peer extends Client {
        private final Socket remote = new Socket();
        private final Character player;
        private final int oid;
        private ChannelOutbox queue;
        private NioSocketChannel channel;

        Peer(Character player, int oid) {
            super(Type.CHANNEL, player.getId(), "127.0.0.1", null, 0, 1);
            this.player = player;
            this.oid = oid;
            player.setClient(this);
        }

        @Override public Character getPlayer() { return player; }

        void attach(ArrayBlockingQueue<Input> work) {
            queue = new ChannelOutbox(channel);
            channel.pipeline().addLast(new MessageToByteEncoder<Packet>() {
                @Override protected void encode(ChannelHandlerContext ctx, Packet packet, ByteBuf out) {
                    byte[] bytes = packet.getBytes();
                    out.writeShort(bytes.length == 4 ? 0 : bytes.length).writeBytes(bytes);
                }
            }, queue, new FixedLengthFrameDecoder(32), new SimpleChannelInboundHandler<ByteBuf>() {
                private int round;

                @Override protected void channelRead0(ChannelHandlerContext ctx, ByteBuf msg) {
                    var bytes = new byte[32];
                    msg.readBytes(bytes);
                    if (!work.offer(new Input(Peer.this, bytes, round++, System.nanoTime()))) ctx.close();
                }
            });
        }

        @Override public void sendPacket(Packet packet) {
            if (!queue.offer(packet) && player.getId() <= PLAYERS) fail("Unexpected active disconnect");
        }

        void acknowledge(int round) {
            byte[] marker = ByteBuffer.allocate(4).putInt(round).array();
            sendPacket(() -> marker);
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

        void handle(Input command, Monster target, MovePlayerHandler movement, Metrics metrics) {
            int round = command.round();
            byte[] bytes = command.message();
            var incoming = ByteBuffer.wrap(bytes).position(24);
            int targetId = incoming.getInt(), damage = incoming.getInt();
            int id = player.getId(), index = round * PLAYERS + id - 1;
            assertEquals(oid, targetId);
            assertEquals(id, damage);
            long start = System.nanoTime();
            metrics.firstGame.accumulateAndGet(start, Math::min);
            metrics.queue[index] = start - metrics.sent.get(index);
            metrics.inbound[index] = command.arrived() - metrics.sent.get(index);
            metrics.wait[index] = Math.max(1, start - command.arrived());
            var buffer = Unpooled.wrappedBuffer(bytes, 0, 24);
            try {
                movement.handlePacket(new ByteBufInPacket(buffer), this);
            } finally {
                buffer.release();
            }
            metrics.move[index] = System.nanoTime() - start;
            assertTrue(player.getMap().damageMonster(player, target, damage));
            player.getMap().broadcastMessage(PacketCreator.damageMonster(targetId, damage));
            metrics.game[index] = System.nanoTime() - start;
            metrics.lastGame.accumulateAndGet(System.nanoTime(), Math::max);
            acknowledge(round);
        }

        void receive(int rounds, Metrics metrics) throws IOException {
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
            assertEquals(rounds, hp);
            assertEquals(rounds, replies);
            for (int id = 1; id <= PLAYERS; id++) {
                if (movements[id] != (player.getId() == id ? 0 : rounds) || attacks[id] != rounds) {
                    fail("Incomplete fanout, source " + id + " receiver " + player.getId());
                }
            }
        }
    }

    static void waitFor(long target) throws InterruptedException {
        long delay = target - System.nanoTime();
        if (delay > 0) TimeUnit.NANOSECONDS.sleep(delay);
    }

    private static Metrics exercise(Endpoints sockets, Monster monster, PooledDataSource pool,
                                    String catalog) throws Exception {
        var metrics = new Metrics();
        var ready = new CountDownLatch(2 * LANES);
        var go = new CountDownLatch(1);
        var clients = Executors.newVirtualThreadPerTaskExecutor();
        var workers = Executors.newFixedThreadPool(LANES * 2);
        try {
            List<Future<Void>> readers = new ArrayList<>();
            List<Future<Void>> tasks = new ArrayList<>();
            for (Peer peer : sockets.peers.subList(0, PLAYERS)) {
                readers.add(clients.submit(() -> {
                    peer.receive(ROUNDS, metrics);
                    metrics.lastReceipt.accumulateAndGet(System.nanoTime(), Math::max);
                    return null;
                }));
            }
            for (int i = 0; i < LANES; i++) {
                final int lane = i;
                tasks.add(workers.submit(() -> {
                    var movement = new MovePlayerHandler();
                    ready.countDown();
                    go.await();
                    for (int n = lane; n < PLAYERS * ROUNDS; n += LANES) {
                        Input input = sockets.work.get(lane).poll(30, TimeUnit.SECONDS);
                        assertNotNull(input);
                        input.peer().handle(input, monster, movement, metrics);
                    }
                    return null;
                }));
                tasks.add(workers.submit(() -> {
                    try (var db = mockStatic(DatabaseConnection.class); var server = mockStatic(Server.class)) {
                        var offline = mock(Server.class);
                        server.when(Server::getInstance).thenReturn(offline);
                        db.when(DatabaseConnection::getConnection).thenAnswer(invocation -> pool.getConnection());
                        try (var con = pool.getConnection()) {
                            MapleMapNetworkCombatTest.verifyInstance(con);
                            assertEquals(catalog, con.getCatalog());
                        }
                        ready.countDown();
                        go.await();
                        for (int n = lane; n < PLAYERS * SAVES; n += LANES) {
                            waitFor(metrics.start + metrics.window * n / (PLAYERS * SAVES));
                            var player = sockets.peers.get(n % PLAYERS).player;
                            assign(player, "dataString", "cycle" + (n / PLAYERS + 1));
                            org.gms.service.HexaMatrixService.getSkills(player.getId()).get(0)
                                    .setSkillLevel(n / PLAYERS + 2);
                            long start = System.nanoTime();
                            assertTrue(player.saveCharToDB(true, null), "Character " + player.getId());
                            metrics.saveEnd[n] = System.nanoTime();
                            metrics.save[n] = metrics.saveEnd[n] - start;
                            metrics.lastSave.accumulateAndGet(metrics.saveEnd[n], Math::max);
                        }
                    }
                    return null;
                }));
            }
            for (int sec = 0; sec < 60 && !ready.await(1, TimeUnit.SECONDS); sec++) {
                for (var task : tasks) if (task.isDone()) task.get();
            }
            assertEquals(0, ready.getCount());
            for (var executor : sockets.loop) {
                var previous = new AtomicLong(System.nanoTime());
                executor.scheduleWithFixedDelay(() -> {
                    long now = System.nanoTime();
                    metrics.lag.add(Math.max(1, now - previous.getAndSet(now) - TimeUnit.MILLISECONDS.toNanos(100)));
                }, 100, 100, TimeUnit.MILLISECONDS);
            }
            metrics.start = System.nanoTime();
            go.countDown();
            for (int index = 0; index < PLAYERS * ROUNDS; index++) {
                if (index % 100 == 0) {
                    for (var task : tasks) if (task.isDone()) task.get();
                    metrics.sample(sockets);
                }
                waitFor(metrics.start + metrics.window * index / (PLAYERS * ROUNDS));
                sockets.peers.get(index % PLAYERS).request(index / PLAYERS, metrics.sent);
            }
            for (var task : tasks) task.get(120, TimeUnit.SECONDS);
            for (var reader : readers) reader.get(45, TimeUnit.SECONDS);
            metrics.total = System.nanoTime() - metrics.start;
            for (int id = 1; id <= PLAYERS; id++) {
                var peer = sockets.peers.get(id - 1);
                assertEquals(new Point(id % 400 + ROUNDS - 1, 40), peer.player.getPosition());
                var stats = peer.queue.stats();
                assertFalse(stats.overloaded());
                assertEquals(0, stats.queued());
                assertEquals((long) ROUNDS * (2 * PLAYERS + 1), stats.written());
            }
            for (Peer peer : sockets.peers.subList(PLAYERS, PLAYERS + SLOW)) {
                assertTrue(peer.channel.closeFuture().await(10, TimeUnit.SECONDS));
                assertTrue(peer.queue.stats().overloaded());
                assertEquals(0, peer.queue.stats().queued());
            }
            return metrics;
        } finally {
            go.countDown();
            workers.shutdownNow();
            clients.shutdownNow();
            for (Peer peer : sockets.peers) peer.remote.close();
            assertTrue(workers.awaitTermination(25, TimeUnit.SECONDS));
            assertTrue(clients.awaitTermination(25, TimeUnit.SECONDS));
        }
    }

    static final class Metrics {
        final int count = PLAYERS * ROUNDS;
        final long window = TimeUnit.SECONDS.toNanos(SECONDS);
        final AtomicLongArray sent = new AtomicLongArray(count);
        final AtomicLong firstGame = new AtomicLong(Long.MAX_VALUE), lastGame = new AtomicLong();
        final long[] saveEnd = new long[PLAYERS * SAVES];
        final AtomicLong lastSave = new AtomicLong(), lastReceipt = new AtomicLong();
        final java.util.Queue<Long> lag = new java.util.concurrent.ConcurrentLinkedQueue<>();
        final long[] inbound = new long[count], wait = new long[count], move = new long[count];
        final long[] queue = new long[count], game = new long[count], ack = new long[count];
        final long[] save = new long[PLAYERS * SAVES];
        long start, total, maxPending;

        void sample(Endpoints sockets) {
            long pending = 0;
            for (int i = 0; i < PLAYERS; i++) pending += sockets.peers.get(i).queue.stats().queued();
            maxPending = Math.max(pending, maxPending);
        }

        void print(Endpoints sockets, long hp) {
            long writes = 0, flushes = 0;
            int peak = 0, peakBytes = 0;
            for (var peer : sockets.peers.subList(0, PLAYERS)) {
                var stats = peer.queue.stats();
                writes += stats.written();
                flushes += stats.flushes();
                peak = Math.max(peak, stats.peakPackets());
                peakBytes = Math.max(peakBytes, stats.peakBytes());
            }
            long during = Arrays.stream(saveEnd).filter(t -> t >= firstGame.get() && t <= lastGame.get()).count();
            assertTrue(during > 0, "No completed saves overlapped combat");
            System.out.printf(Locale.ROOT, "SUSTAINED players=%d slowClosed=%d rounds=%d seconds=%d commands=%d "
                    + "packets=%d saves=%d hp=%d elapsedMs=%.2f saveEndMs=%.2f peakPackets=%d peakBytes=%d "
                    + "sampledQueued=%d flushes=%d savesDuringBattle=%d battleMs=%.2f receiptEndMs=%.2f %s %s %s %s %s %s %s %s%n", PLAYERS, SLOW, ROUNDS, SECONDS, count,
                    writes - count, save.length, hp, total / 1e6, (lastSave.get() - start) / 1e6,
                    peak, peakBytes, maxPending, flushes, during,
                    (lastGame.get() - firstGame.get()) / 1e6, (lastReceipt.get() - start) / 1e6,
                    percentiles("eventLoopLag", lag.stream().mapToLong(Long::longValue).toArray()),
                    percentiles("inbound", inbound), percentiles("workerWait", wait), percentiles("move", move),
                    percentiles("dispatch", queue), percentiles("game", game),
                    percentiles("ack", ack), percentiles("save", save));
        }

        static String percentiles(String key, long[] values) {
            return summarize(key, values, 1);
        }

        // 计划时刻恰好命中时迟发量为零。其余耗时仍以零代表未完成。
        static String dispatchLag(long[] values) {
            return summarize("lag", values, 0);
        }

        private static String summarize(String key, long[] values, long minimum) {
            if (values.length == 0) return key + "Samples=0";
            Arrays.sort(values);
            assertTrue(values[0] >= minimum, () -> key + " minimum=" + values[0]);
            return String.format(Locale.ROOT, "%sP50ms=%.3f %sP95ms=%.3f %sP99ms=%.3f",
                    key, values[(values.length - 1) / 2] / 1e6, key, values[(values.length - 1) * 95 / 100] / 1e6,
                    key, values[(values.length - 1) * 99 / 100] / 1e6);
        }
    }
}
