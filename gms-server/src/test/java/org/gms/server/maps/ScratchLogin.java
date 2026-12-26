package org.gms.server.maps;

import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.socket.nio.NioSocketChannel;
import org.apache.ibatis.datasource.pooled.PooledDataSource;
import org.gms.client.Client;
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
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReferenceArray;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * 单独 JVM、一次性回环库的双连接登录。登录、选角、角色目录、票据、账号状态和在线所有权均用生产实现。
 * 世界与频道目录只提供本场景的一个入口。频道通过真实票据和数据库归属校验后使用预建战斗角色，
 * 不执行完整 PlayerLoggedinHandler 的资源载入、脚本和进图广播。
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
    private final ThreadPoolExecutor workers;
    private volatile int channelPort;
    private volatile boolean stopping;

    static ScratchLogin seed(Connection db, PooledDataSource pool, MapleMapBroadcastFixture scene,
                             int players, String password) throws Exception {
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
        for (String setting : List.of("no_password", "automatic_register", "use_debug_show_rcvd_packet",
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
        return new ScratchLogin(pool, schema, scene, players);
    }

    private ScratchLogin(PooledDataSource pool, String schema, MapleMapBroadcastFixture scene, int players) {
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
        var factory = Thread.ofPlatform().daemon().name("scratch-login-", 0).factory();
        workers = new ThreadPoolExecutor(4, 4, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(32),
                task -> factory.newThread(() -> {
                    // 静态替身仅限这四条测试线程，避免在每个请求重新安装，也不会影响战斗和存档。
                    try (var source = mockStatic(DatabaseConnection.class); var service = offlineServer()) {
                        source.when(DatabaseConnection::getConnection).thenAnswer(call -> pool.getConnection());
                        task.run();
                    }
                }));
    }

    private org.mockito.MockedStatic<Server> offlineServer() {
        return mockStatic(Server.class, invocation -> invocation.getMethod().getName().equals("getInstance")
                ? server : invocation.callRealMethod());
    }

    @FunctionalInterface
    private interface Action {
        void run() throws Exception;
    }

    private void onWorker(Action work) throws Exception {
        var job = workers.submit(() -> {
            if (stopping) throw new IllegalStateException("Login fixture stopping");
            work.run();
            return null;
        });
        try {
            job.get(45, TimeUnit.SECONDS);
        } catch (java.util.concurrent.TimeoutException | InterruptedException abort) {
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
        workers.shutdown();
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

    private final class LoginPeer extends Client {
        private final int actor;
        private final NioSocketChannel socket;
        private final List<Packet> replies = new ArrayList<>(2);
        private volatile boolean selected;
        private volatile String stage = "handshake";
        private Client entering;

        LoginPeer(int id, NioSocketChannel socket) {
            super(Type.LOGIN, 10000L + id, socket.remoteAddress().getAddress().getHostAddress(), null, 0, 1);
            this.actor = id;
            this.socket = socket;
        }

        @Override public void channelActive(ChannelHandlerContext ctx) {}
        @Override public boolean isSessionActive() { return socket.isActive(); }
        @Override public void closeSession() { socket.close(); }
        @Override public void sendPacket(Packet packet) { replies.add(packet); }
        // 正常选角时已释放登录端。异常退出统一等所有工作线程停止后处理，不能并发清理尚在使用的凭据。
        @Override public void channelInactive(ChannelHandlerContext ctx) {}
        @Override public void exceptionCaught(ChannelHandlerContext ctx, Throwable failure) {
            try {
                String location = "unknown";
                for (var frame : failure.getStackTrace()) {
                    if (frame.getClassName().startsWith("org.gms.")) {
                        location = frame.getClassName() + "." + frame.getMethodName() + ":" + frame.getLineNumber();
                        break;
                    }
                }
                System.err.printf("LOGIN_ERROR actor=%d stage=%s type=%s at=%s%n",
                        actor, stage, failure.getClass().getSimpleName(), location);
            } finally {
                socket.close();
            }
        }

        @Override public void channelRead(ChannelHandlerContext ctx, Object message) throws Exception {
            if (!(message instanceof InPacket request)) throw new IllegalArgumentException("Not a login packet");
            onWorker(() -> {
                // 只允许本次分配的账号和角色。直接调用原处理器以免通用异常日志记录凭据。
                ThreadLocalUtil.setCurrentClient(this);
                try {
                    boolean first = !isLoggedIn();
                    stage = first ? "password" : "select";
                    assertFalse(selected);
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
                    stage = first ? "authenticated" : "transition";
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
                        selected = true;
                    }
                    updateLastPacket();
                    for (Packet reply : replies) socket.writeAndFlush(reply).addListener(ChannelFutureListener.CLOSE_ON_FAILURE);
                    replies.clear();
                } finally {
                    ThreadLocalUtil.removeCurrentClient();
                }
            });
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
        assertTrue(logins.get(actorId).selected && channels.get(actorId) == null);
        onWorker(() -> {
            assertTrue(peer.tryacquireClient());
            try {
                assertFalse(peer.isLoggedIn());
                assertNull(peer.getPlayer());
                assertTrue(peer.getAccID() <= 0);
                assertEquals(0, peer.getWorld());
                assertEquals(1, peer.getChannel());
                var ticket = server.takeCharacterTransition(peer, actorId, true);
                assertNotNull(ticket);
                assertEquals(actorId, ticket.accountId());
                assertNull(server.takeCharacterTransition(peer, actorId, true), "A ticket can only be consumed once");
                sessions.clearLoginHost(peer, ticket.hwid());
                var player = scene.clients[actorId - 1].getPlayer();
                assertEquals(actorId, player.getId());
                assertEquals(ticket.accountId(), player.getAccountId());
                // 角色模板由场景提供，另查当前库中所属账号与世界，不能只信进程内的缓存。
                try (var con = pool.getConnection()) {
                    var owned = BorrowedMapper.call(con, GameLoginMapper.class,
                            m -> m.characters(ticket.accountId(), peer.getWorld()));
                    assertEquals(1, owned.size());
                    assertEquals(actorId, owned.getFirst().id());
                    assertEquals(player.getName(), owned.getFirst().name());
                }
                assertTrue(ticket.expiresAt() >= server.getCurrentTime());
                peer.setHwid(ticket.hwid());
                peer.setAccID(ticket.accountId());
                logins.get(actorId).entering = peer;
                assertEquals(Client.LOGIN_SERVER_TRANSITION, peer.getLoginState());
                peer.updateLoginState(Client.LOGIN_LOGGEDIN);
                assertTrue(sessions.ownsOnlineClient(peer) && peer.isLoggedIn());
                assertTrue(channels.compareAndSet(actorId, null, peer));
                confirmState(actorId, Client.LOGIN_LOGGEDIN);
                peer.setPlayer(player);
                player.setClient(peer);
                MapleMapSustainedCombatTest.assign(player, "loggedIn", true);
                peer.updateLastPacket();
                peer.sendPacket(PacketCreator.getClientConfig());
            } finally {
                peer.releaseClient();
            }
        });
    }

    void verify(Connection db) throws Exception {
        assertEquals(schema, db.getCatalog());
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
    }

    private void logout(int id, LoginPeer login) throws Exception {
        Client owner = sessions.onlineClient(id);
        Client entering = login.entering;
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
                                    new java.sql.Timestamp(server.getCurrentTime())));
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
        workers.close();
        assertTrue(workers.isTerminated());
        try (var source = mockStatic(DatabaseConnection.class); var service = offlineServer()) {
            source.when(DatabaseConnection::getConnection).thenAnswer(call -> pool.getConnection());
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
