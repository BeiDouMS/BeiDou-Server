package org.gms.server.maps;

import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.socket.nio.NioSocketChannel;
import org.apache.ibatis.datasource.pooled.PooledDataSource;
import org.gms.client.Client;
import org.gms.client.LoginVerification;
import org.gms.net.netty.ChannelIngress;
import org.gms.config.GameConfig;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.GameLoginMapper;
import org.gms.manager.ServerManager;
import org.gms.net.PacketHandler;
import org.gms.net.opcodes.RecvOpcode;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.Packet;
import org.gms.net.server.Server;
import org.gms.net.server.coordinator.session.SessionCoordinator;
import org.gms.net.server.handlers.login.CharSelectedHandler;
import org.gms.net.server.handlers.login.LoginPasswordHandler;
import org.gms.net.server.world.World;
import org.gms.util.BCrypt;
import org.gms.util.DatabaseConnection;
import org.gms.util.PacketCreator;
import org.gms.util.ThreadLocalUtil;
import org.mockito.MockedStatic;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.sql.Connection;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicReferenceArray;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * 单独 JVM、一次性回环库的双连接登录。登录、选角、角色目录、票据、账号状态和在线所有权均用生产实现。
 * ScratchFieldEntry 提供隔离的世界、地图和资源服务。频道通过 PlayerLoggedinHandler 读库进图，
 * 验证世界、频道及地图登记后，给同一个角色装配本场战斗与存档样本。
 */
final class ScratchLogin implements AutoCloseable {
    private final MapleMapBroadcastFixture scene;
    private final PooledDataSource pool;
    private final String schema;
    private final AtomicReferenceArray<LoginPeer> logins;
    private final AtomicReferenceArray<Client> channels;
    private final SessionCoordinator sessions = SessionCoordinator.getInstance();
    private final LoginPasswordHandler passwordHandler = new LoginPasswordHandler();
    private final CharSelectedHandler selection = new CharSelectedHandler();
    private final Server server;
    private final ScratchLoginQueue passwords;
    private final ScratchFieldEntry field;
    private final TransitionWorkers selections;
    private final TransitionWorkers entries;
    private final ThreadLocal<OfflineScope> binding = new ThreadLocal<>();
    private final AtomicBoolean failed = new AtomicBoolean();
    private volatile int channelPort;
    private volatile boolean stopping;

    static ScratchLogin seed(Connection db, PooledDataSource pool, MapleMapBroadcastFixture scene,
                             int players, String password, EncryptedSkillScene skills, EncryptedSaveFixture extra) throws Exception {
        assertNull(ServerManager.getApplicationContext());
        assertTrue(players > 0 && players <= 1000 && players <= scene.clients.length);
        assertTrue(password != null && password.length() >= 16 && password.length() <= 64);
        String schema = db.getCatalog();
        assertTrue(schema != null && schema.matches("bd_wire_[0-9a-f]{32}"));
        String expected = MapleMapNetworkCombatTest.scratchDataSource().getUrl().replace("/?", "/" + schema + "?");
        assertTrue(expected.equals(pool.getUrl()));
        MapleMapNetworkCombatTest.verifyInstance(db);
        try (var con = pool.getConnection()) {
            MapleMapNetworkCombatTest.verifyInstance(con);
            assertEquals(schema, con.getCatalog());
        }
        // 只接受离线夹具已生成且尚未启用的普通账号。禁止无密码、自动注册及原文调试路径。
        for (String setting : List.of("deterred_multi_client", "no_password", "automatic_register", "use_debug_show_rcvd_packet",
                "enable_pin", "enable_pic")) {
            assertFalse(GameConfig.getServerBoolean(setting), "Unexpected login profile");
        }
        try (var sql = db.createStatement(); var rows = sql.executeQuery("""
                SELECT COUNT(*),COUNT(DISTINCT a.id),MIN(a.id),MAX(a.id)
                FROM accounts a JOIN characters c ON c.accountid = a.id
                WHERE a.id=c.id AND a.name=CONCAT('actor',c.id) AND a.name=c.name AND a.webadmin=0
                  AND a.password='' AND a.loggedin=0 AND a.banned=1 AND c.world=0
                """)) {
            assertTrue(rows.next());
            assertEquals(players, rows.getInt(1));
            assertEquals(players, rows.getInt(2));
            assertEquals(1, rows.getInt(3));
            assertEquals(players, rows.getInt(4));
        }
        for (String ddl : List.of("V1.0.16__create_hwid", "V1.0.18__create_ban")) {
            var script = new ResourceDatabasePopulator(new ClassPathResource("db/migration/" + ddl + ".sql"));
            script.setCommentPrefixes("--", "#");
            script.populate(db);
        }
        // 一次测试共用父进程在内存中生成的临时凭据，每次认证仍单独执行生产口令校验。
        try (var update = db.prepareStatement("""
                UPDATE accounts SET password=?, banned=0, tos=1, gender=0
                WHERE id BETWEEN 1 AND ? AND name=CONCAT('actor',id) AND webadmin=0
                  AND password='' AND loggedin=0 AND banned=1
                """)) {
            update.setString(1, BCrypt.hashpw(password, BCrypt.gensalt(12)));
            update.setInt(2, players);
            assertEquals(players, update.executeUpdate());
        }
        for (int n = 0; n < players; n++) {
            var player = scene.clients[n].getPlayer();
            assertEquals(n + 1, player.getId());
            assertEquals(n + 1, player.getAccountId());
            assertNull(SessionCoordinator.getInstance().onlineClient(n + 1));
            MapleMapSustainedCombatTest.assign(player, "loggedIn", false);
        }
        return new ScratchLogin(pool, schema, scene, players, skills, extra);
    }

    private ScratchLogin(PooledDataSource pool, String schema, MapleMapBroadcastFixture scene, int players, EncryptedSkillScene skills, EncryptedSaveFixture extra) throws Exception {
        this.pool = pool;
        this.schema = schema;
        this.scene = scene;
        logins = new AtomicReferenceArray<>(players + 1);
        channels = new AtomicReferenceArray<>(players + 1);
        // 构造独立 Server，仅替代世界、地址与离线时钟。保留原角色视图查询及 CharacterTransitions。
        World world = mock(World.class, withSettings().stubOnly());
        server = mock(Server.class, withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS).stubOnly());
        doReturn(List.of(world)).when(server).getWorlds();
        doReturn(world).when(server).getWorld(0);
        doAnswer(call -> System.currentTimeMillis()).when(server).getCurrentTime();
        doAnswer(call -> new String[]{"127.0.0.1", Integer.toString(channelPort)})
                .when(server).getInetSocket(any(Client.class), eq(0), eq(1));
        // SET_FIELD 先于地图成对出场。已收包的客户端会再发选角，不能让它排在整批出场之后。
        // 进图并发取客户端的在途上限，单独保留选角工人。临时库的 10 连接上限与原排队总容量不变。
        field = new ScratchFieldEntry(server, world, scene, players, skills, extra);
        assertEquals(0, LoginVerification.stats().started(), "Run this fixture in a fresh JVM");
        passwords = new ScratchLoginQueue();
        selections = TransitionWorkers.selections(threads("scratch-select-"));
        entries = TransitionWorkers.entries(threads("scratch-entry-"));
    }

    private ThreadFactory threads(String name) {
        var factory = Thread.ofPlatform().daemon().name(name, 0).factory();
        return task -> factory.newThread(() -> {
            // 先进入线程池自身的 Worker。首次绑定失败也必须由具体任务接收异常，否则无法等待线程池结束。
            try {
                task.run();
            } finally {
                var active = binding.get();
                binding.remove();
                if (active != null) active.close();
            }
        });
    }

    private record OfflineScope(MockedStatic<DatabaseConnection> source, MockedStatic<Server> service)
            implements AutoCloseable {
        @Override public void close() {
            try {
                service.close();
            } finally {
                source.close();
            }
        }
    }

    private OfflineScope offline() {
        var source = mockStatic(DatabaseConnection.class);
        try {
            source.when(DatabaseConnection::getConnection).thenAnswer(call -> pool.getConnection());
            return new OfflineScope(source, mockStatic(Server.class, invocation ->
                    invocation.getMethod().getName().equals("getInstance") ? server : invocation.callRealMethod()));
        } catch (RuntimeException | Error failure) {
            source.close();
            throw failure;
        }
    }

    private void bindWorker() {
        if (binding.get() == null) binding.set(offline());
    }

    @FunctionalInterface
    interface Action {
        void run() throws Exception;
    }

    static final class TransitionWorkers implements AutoCloseable {
        private final ThreadPoolExecutor pool;
        private final AtomicInteger active = new AtomicInteger();
        private final AtomicInteger peak = new AtomicInteger();
        private final AtomicInteger completed = new AtomicInteger();
        private final AtomicLong maxWait = new AtomicLong();
        private final AtomicLong workTime = new AtomicLong();

        static TransitionWorkers selections(ThreadFactory threads) {
            return new TransitionWorkers(1, 8, threads);
        }

        static TransitionWorkers entries(ThreadFactory threads) {
            return new TransitionWorkers(ScratchLoginPeer.REQUEST_LIMIT, 24, threads);
        }

        private TransitionWorkers(int workers, int capacity, ThreadFactory threads) {
            pool = new ThreadPoolExecutor(workers, workers, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(capacity), threads);
        }

        Future<Void> submit(Action action) {
            long queued = System.nanoTime();
            return pool.submit(() -> {
                long start = System.nanoTime();
                maxWait.accumulateAndGet(start - queued, Math::max);
                peak.accumulateAndGet(active.incrementAndGet(), Math::max);
                try {
                    action.run();
                    completed.incrementAndGet();
                    return null;
                } finally {
                    active.decrementAndGet();
                    workTime.addAndGet(System.nanoTime() - start);
                }
            });
        }

        void verify(String stage, int players) {
            assertEquals(players, completed.get(), stage);
            assertEquals(0, active.get(), stage);
            assertTrue(peak.get() > 0 && peak.get() <= pool.getMaximumPoolSize(), stage);
            System.out.printf(Locale.ROOT,
                    "FIELD_TRANSITIONS stage=%s completed=%d workers=%d peak=%d maxWaitMs=%.3f meanWorkMs=%.3f%n",
                    stage, players, pool.getMaximumPoolSize(), peak.get(), maxWait.get() / 1e6, workTime.get() / 1e6 / players);
        }

        void stopAccepting() {
            pool.shutdown();
        }

        @Override public void close() {
            stopAccepting();
            // 等待者即使被中断，也不应 interrupt 正在交接的处理器或抛弃尚未通知等待者的 Future。
            boolean interrupted = false;
            while (!pool.isTerminated()) {
                try {
                    pool.awaitTermination(1, TimeUnit.DAYS);
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    private void onWorker(TransitionWorkers workers, Action work) throws Exception {
        var job = workers.submit(() -> {
            if (stopping) throw new IllegalStateException("Login fixture stopping");
            bindWorker();
            work.run();
        });
        try {
            job.get(45, TimeUnit.SECONDS);
        } catch (TimeoutException | InterruptedException abort) {
            // 等待者退出并不代表 JDBC 已结束。禁止排入新请求，交给 close 等待全部在途写入。
            stopAccepting();
            throw abort;
        } catch (ExecutionException e) {
            if (e.getCause() instanceof Exception error) throw error;
            if (e.getCause() instanceof Error error) throw error;
            throw new AssertionError(e);
        }
    }

    private synchronized void stopAccepting() {
        stopping = true;
        passwords.stopAccepting();
        selections.stopAccepting();
        entries.stopAccepting();
    }

    synchronized Client login(int actorId, NioSocketChannel socket, int port) {
        if (stopping) throw new IllegalStateException("Login fixture stopping");
        assertTrue(actorId > 0 && actorId < logins.length());
        assertTrue(socket.isActive() && socket.localAddress().getAddress().isLoopbackAddress()
                && socket.remoteAddress().getAddress().isLoopbackAddress());
        assertTrue(port > 1023 && port <= 65535 && port != socket.localAddress().getPort());
        if (channelPort == 0) channelPort = port;
        assertEquals(channelPort, port);
        var peer = new LoginPeer(actorId, socket);
        assertTrue(logins.compareAndSet(actorId, null, peer));
        return peer;
    }

    private enum Stage { HANDSHAKE, PASSWORD, AUTHENTICATED, SELECTING, SELECTED }

    private final class LoginPeer extends Client {
        private final int actor;
        private final NioSocketChannel socket;
        private final List<Packet> replies = new ArrayList<>(2);
        private volatile Stage stage = Stage.HANDSHAKE;
        private final AtomicReference<Client> entering = new AtomicReference<>();

        LoginPeer(int id, NioSocketChannel socket) {
            super(Type.LOGIN, 10000L + id, socket.remoteAddress().getAddress().getHostAddress(), null, 0, 1);
            this.actor = id;
            this.socket = socket;
        }

        @Override public void channelActive(ChannelHandlerContext ctx) {
            bindTransport(ctx, (ChannelIngress) ctx.handler());
        }
        @Override public boolean isSessionActive() { return socket.isActive(); }
        @Override public void closeSession() { socket.close(); }
        @Override public void sendPacket(Packet packet) { replies.add(packet); }
        // 正常选角时已释放登录端。异常退出统一等所有工作线程停止后处理，不能并发清理尚在使用的凭据。
        @Override public void channelInactive(ChannelHandlerContext ctx) {
            if (stage != Stage.SELECTED && !stopping) failLogin(new IllegalStateException("Early login disconnect"));
        }

        @Override public void exceptionCaught(ChannelHandlerContext ctx, Throwable failure) { failLogin(failure); }

        private void failLogin(Throwable failure) {
            try {
                if (stopping || !failed.compareAndSet(false, true)) return;
                stopAccepting();
                String location = "unknown";
                for (var frame : failure.getStackTrace()) {
                    if (frame.getClassName().startsWith("org.gms.")) {
                        location = frame.getClassName() + "." + frame.getMethodName() + ":" + frame.getLineNumber();
                        break;
                    }
                }
                System.err.printf("LOGIN_ERROR actor=%d stage=%s type=%s at=%s%n",
                        actor, stage, failure.getClass().getSimpleName(), location);
                // 有一个请求失败，本次全量证明即无效。及时唤醒按编号等响应的负载端。
                for (int i = 1; i < logins.length(); i++) {
                    var peer = logins.get(i);
                    if (peer != null && peer.stage != Stage.SELECTED) peer.socket.close();
                }
            } finally {
                socket.close();
            }
        }

        @Override public void channelRead(ChannelHandlerContext ctx, Object message) throws Exception {
            if (!(message instanceof InPacket request)) throw new IllegalArgumentException("Not a login packet");
            // 每个连接由 ChannelIngress 串行派发。直接进入生产验证器，避免在验证器前另排一次队。
            if (stage == Stage.HANDSHAKE) {
                stage = Stage.PASSWORD;
                passwords.dispatch(request, packet -> {
                    // 与生产端相同，在当前连接的入站虚拟线程执行处理器，等待 CPU 池时让出载体。
                    try (var ignored = offline()) {
                        handle(packet, true);
                    }
                });
            } else {
                assertEquals(Stage.AUTHENTICATED, stage);
                stage = Stage.SELECTING;
                byte[] copy = ScratchLoginQueue.copy(request);
                onWorker(selections, () -> ScratchLoginQueue.process(copy, packet -> handle(packet, false)));
            }
        }

        private void handle(InPacket request, boolean first) throws Exception {
            // 只允许本次分配的账号和角色。直接调用原处理器以免通用异常日志记录凭据。
            assertTrue(socket.isActive() && !stopping);
            ThreadLocalUtil.setCurrentClient(this);
            try {
                short opcode = request.readShort();
                int position = request.getPosition();
                if (first) {
                    assertEquals(RecvOpcode.LOGIN_PASSWORD.getValue(), opcode);
                    assertTrue(("actor" + actor).equals(request.readString()));
                    assertTrue(sessions.canStartLoginSession(this));
                } else {
                    assertEquals(RecvOpcode.CHAR_SELECT.getValue(), opcode);
                    assertEquals(actor, request.readInt());
                }
                request.seek(position);
                PacketHandler handler = first ? passwordHandler : selection;
                assertTrue(handler.validateState(this));
                handler.handlePacket(request, this);
                assertEquals(0, request.available());
                assertEquals(actor, getAccID());
                assertTrue(server.haveCharacterEntry(actor, actor));
                assertEquals(0, server.getCharacterWorld(actor));
                assertTrue(sessions.ownsOnlineClient(this));
                if (first) {
                    assertTrue(isLoggedIn());
                    confirmState(actor, LOGIN_LOGGEDIN);
                    assertEquals(2, replies.size());
                    expect(replies.getFirst(), SendOpcode.LOGIN_STATUS);
                    expect(replies.getLast(), SendOpcode.CLIENT_CONFIG);
                } else {
                    assertTrue(isInTransition() && !isLoggedIn());
                    confirmState(actor, LOGIN_SERVER_TRANSITION);
                    assertEquals(1, replies.size());
                    expect(replies.getFirst(), SendOpcode.SERVER_IP);
                    sessions.closeLoginSession(this);
                }
                assertTrue(socket.isActive() && !stopping);
                updateLastPacket();
                var outbound = List.copyOf(replies);
                replies.clear();
                // 下一阶段可能由另一个工人立即接手。发布阶段前完成所有会话修改。
                stage = first ? Stage.AUTHENTICATED : Stage.SELECTED;
                for (Packet reply : outbound) socket.writeAndFlush(reply).addListener(ChannelFutureListener.CLOSE_ON_FAILURE);
            } finally {
                ThreadLocalUtil.removeCurrentClient();
            }
        }
    }

    private static void expect(Packet packet, SendOpcode opcode) {
        byte[] bytes = packet.getBytes();
        assertEquals(opcode.getValue(), (bytes[0] & 255) | (bytes[1] & 255) << 8);
    }

    private void confirmState(int actor, int expected) throws Exception {
        try (var con = pool.getConnection()) {
            var row = BorrowedMapper.call(con, GameLoginMapper.class, mapper -> mapper.session(actor));
            assertEquals(expected, row.getState());
            assertNotNull(row.getLastLogin());
        }
    }

    void claim(Client peer, int actorId, InPacket request) throws Exception {
        assertTrue(actorId > 0 && actorId < channels.length());
        assertEquals(RecvOpcode.PLAYER_LOGGEDIN.getValue(), request.readShort());
        assertEquals(actorId, request.readInt());
        assertEquals(0, request.available());
        var login = logins.get(actorId);
        assertTrue(login.stage == Stage.SELECTED && channels.get(actorId) == null);
        request.seek(request.getPosition() - Integer.BYTES);
        // 超时后入站线程会释放原帧，工人仍可能在执行真实处理器。
        byte[] copy = ScratchLoginQueue.copy(request);
        onWorker(entries, () -> {
            assertFalse(peer.isLoggedIn());
            assertNull(peer.getPlayer());
            assertTrue(peer.getAccID() <= 0);
            assertEquals(0, peer.getWorld());
            assertEquals(1, peer.getChannel());
            assertTrue(login.entering.compareAndSet(null, peer), "Duplicate field entry");
            ScratchLoginQueue.process(copy, packet -> field.enter(peer, actorId, packet));
            assertNull(server.takeCharacterTransition(peer, actorId, true), "A ticket can only be consumed once");
            assertTrue(sessions.ownsOnlineClient(peer) && peer.isLoggedIn());
            assertTrue(channels.compareAndSet(actorId, null, peer));
            confirmState(actorId, Client.LOGIN_LOGGEDIN);
            peer.updateLastPacket();
            if (field.last()) {
                for (int n = 1; n < channels.length(); n++) {
                    channels.get(n).sendPacket(PacketCreator.getClientConfig());
                }
                System.out.println("FIELD_SERVER loaded=" + (channels.length() - 1) + " map=" + scene.map.getId());
            }
        });
    }

    void verify(Connection db) throws Exception {
        assertEquals(schema, db.getCatalog());
        assertFalse(failed.get());
        var stats = passwords.stats();
        assertEquals(channels.length() - 1, stats.requests());
        assertEquals(stats.requests(), stats.approved());
        assertEquals(0, stats.inFlight());
        selections.verify("select", stats.approved());
        entries.verify("entry", stats.approved());
        try (var sql = db.createStatement(); var rows = sql.executeQuery("""
                SELECT a.id,c.id FROM accounts a JOIN characters c ON c.accountid=a.id
                 WHERE a.loggedin=2 AND a.banned=0 AND a.webadmin=0 AND a.lastlogin IS NOT NULL
                   AND a.hwid<>'' AND a.macs<>'' AND c.world=0 ORDER BY a.id
                """)) {
            for (int id = 1; id < channels.length(); id++) {
                assertTrue(rows.next());
                assertEquals(id, rows.getInt(1));
                assertEquals(id, rows.getInt(2));
                var peer = channels.get(id);
                assertNotNull(peer);
                assertTrue(sessions.ownsOnlineClient(peer) && sessions.isAccountOnline(id));
                assertSame(scene.clients[id - 1].getPlayer(), peer.getPlayer());
            }
            assertFalse(rows.next());
        }
        var poolStats = LoginVerification.stats();
        var service = LoginVerification.serviceStats();
        System.out.printf(Locale.ROOT, "AUTH_SERVICE authPid=%d authStarts=%d authReplies=%d%n",
                service.pid(), service.starts(), service.replies());
        if (!Boolean.getBoolean("maple.loginInProcess")) {
            assertTrue(service.pid() > 0 && service.pid() != ProcessHandle.current().pid());
            assertEquals(1, service.starts());
            assertEquals(stats.approved(), service.replies());
        }
        var unavailable = LoginVerification.outcomes();
        System.out.printf(Locale.ROOT, "AUTH_GUARD limit=%d processors=%d timedOut=%d rejected=%d cancelled=%d failed=%d%n",
                LoginVerification.parallelism(), Runtime.getRuntime().availableProcessors(),
                unavailable.timedOut(), unavailable.rejected(), unavailable.cancelled(), unavailable.failed());
        assertEquals(0L, unavailable.timedOut() + unavailable.rejected() + unavailable.cancelled() + unavailable.failed());
        assertEquals(stats.approved(), poolStats.started());
        assertEquals(poolStats.started(), poolStats.guarded(), "Missing ingress login budget");
        assertEquals(0, poolStats.queued());
        assertEquals(0, poolStats.running());
        assertEquals(poolStats.started(), poolStats.completed());
        assertTrue(poolStats.peakRunning() > 0 && poolStats.peakRunning() <= poolStats.largestPool());
        System.out.printf(Locale.ROOT, "AUTH_EXEC completed=%d concurrent=%d workMeanMs=%.3f cpuSamples=%d cpuMeanMs=%.3f%n",
                poolStats.completed(), poolStats.peakRunning(), poolStats.workNanos() / 1e6 / poolStats.completed(),
                poolStats.cpuSamples(), poolStats.cpuSamples() == 0 ? -1d : poolStats.cpuNanos() / 1e6 / poolStats.cpuSamples());
        assertTrue(poolStats.largestPool() <= LoginVerification.parallelism());
        System.out.printf(Locale.ROOT, "LOGIN_BURST requests=%d peakInFlight=%d approved=%d arrivalMs=%.3f "
                        + "peakWorkers=%d maxWaitMs=%.3f meanWaitMs=%.3f peakQueued=%d guarded=%d%n",
                stats.requests(), stats.peakInFlight(), stats.approved(), stats.arrivalMs(),
                poolStats.largestPool(), poolStats.maxWaitNanos() / 1e6,
                poolStats.waitNanos() / 1e6 / poolStats.started(), poolStats.peakQueued(), poolStats.guarded());
    }

    private void logout(int id, LoginPeer login) throws Exception {
        Client owner = sessions.onlineClient(id);
        Client entering = login.entering.get();
        if (owner != null) {
            // 只有已登记的所属连接可清理在线态。早于返回的异常也可能已取得所有权。
            assertTrue(owner == login || owner == entering, "Unexpected session owner");
            owner.updateLoginState(Client.LOGIN_NOTLOGGEDIN);
        } else if (login.isInTransition()) {
            // 频道尚未领到票据时，生产孤立连接更新只能回收 loggedin=1。
            login.updateLoginState(Client.LOGIN_NOTLOGGEDIN);
            if (entering != null) {
                // 频道 CAS 已提交、注册在线连接前失败。仅在临时库按读到的登录时间回收这一代。
                try (var con = pool.getConnection()) {
                    BorrowedMapper.call(con, GameLoginMapper.class, mapper -> {
                        var state = mapper.session(id);
                        if (state.getState() == Client.LOGIN_LOGGEDIN) {
                            assertEquals(1, mapper.releaseStale(id, state.getState(), state.getLastLogin(),
                                    new Timestamp(server.getCurrentTime())));
                        }
                        return null;
                    });
                }
            }
        }
        if (entering != null) sessions.closeSession(entering, false);
        server.unregisterLoginState(login);
        sessions.closeLoginSession(login);
        assertTrue(sessions.onlineClient(id) == null);
    }

    @Override public void close() throws Exception {
        stopAccepting();
        // 所有 submit（包括 get 超时的任务）彻底结束，才能在调用线程执行清理。
        // 不向原线程池投放登出任务，避免另一个空闲工人越过尚未返回的登录 SQL。
        passwords.close();
        selections.close();
        entries.close();
        try (var ignored = offline()) {
            for (int id = 1; id < logins.length(); id++) {
                var login = logins.get(id);
                if (login != null) logout(id, login);
            }
            try (var con = pool.getConnection(); var sql = con.createStatement();
                 var rows = sql.executeQuery("SELECT COUNT(*) FROM accounts WHERE loggedin<>0")) {
                assertTrue(rows.next());
                assertEquals(0, rows.getInt(1));
            }
        }
    }
}
