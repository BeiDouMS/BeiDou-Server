package org.gms.server.maps;

import org.gms.net.opcodes.RecvOpcode;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.OutPacket;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** 只支持父进程为本轮随机隔离库创建的角色。协议地址只校验，绝不跟随服务器重定向。 */
final class ScratchLoginPeer implements AutoCloseable {
    static final int TIMEOUT_MS = 900_000;
    static final int REQUEST_LIMIT = 8;
    private final Semaphore requests = new Semaphore(REQUEST_LIMIT, true);
    private final AtomicInteger active = new AtomicInteger();
    private final AtomicInteger peak = new AtomicInteger();
    private final int loginPort;
    private final int channelPort;
    private final String secret;

    ScratchLoginPeer(String line) throws IOException {
        String[] fields = line.split(" ");
        if (fields.length != 4 || !"FIXTURE_BURST".equals(fields[0]) || !fields[3].matches("[A-Za-z0-9_-]{32}")) {
            throw new IOException("Missing isolated login fixture");
        }
        loginPort = Integer.parseInt(fields[1]);
        channelPort = Integer.parseInt(fields[2]);
        if (loginPort < 1024 || loginPort > 65535 || channelPort < 1024 || channelPort > 65535) {
            throw new IOException("Invalid fixture port");
        }
        secret = fields[3];
    }

    // 此进程没有 Spring 上下文，所有夹具字段均在 083 各区服编码的 ASCII 子集中。
    private static void ascii(OutPacket packet, String value) {
        byte[] bytes = value.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        packet.writeShort(bytes.length);
        packet.writeBytes(bytes);
    }

    private Socket[] sockets;
    private Encrypted083Peer[] logins;

    // 先完成所有独立握手。每个参与者都到达同一个起跑点之后，才允许发出第一份认证请求。
    long[] submitTogether(int players) throws Exception {
        sockets = new Socket[players];
        logins = new Encrypted083Peer[players];
        byte[][] payloads = new byte[players][];
        try {
            handshake(payloads);
            return release(payloads);
        } finally {
            for (byte[] bytes : payloads) if (bytes != null) Arrays.fill(bytes, (byte) 0);
        }
    }

    private void handshake(byte[][] payloads) throws IOException {
        for (int index = 0; index < payloads.length; index++) {
            int id = index + 1;
            Socket socket = sockets[index] = new Socket();
            socket.setSoTimeout(TIMEOUT_MS);
            socket.setTcpNoDelay(true);
            socket.connect(new InetSocketAddress("127.0.0.1", loginPort), 5000);
            logins[index] = new Encrypted083Peer(socket);
            var request = OutPacket.create(RecvOpcode.LOGIN_PASSWORD);
            ascii(request, "actor" + id);
            ascii(request, secret);
            request.writeBytes(new byte[6]);
            request.writeBytes(new byte[]{1, 2, 3, 4});
            payloads[index] = request.getBytes();
        }
    }

    private long[] release(byte[][] payloads) throws Exception {
        int players = payloads.length;
        var ready = new CountDownLatch(players);
        var release = new CountDownLatch(1);
        long[] started = new long[players], submitted = new long[players];
        try (var tasks = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<?>[] jobs = new Future<?>[players];
            try {
                for (int n = 0; n < players; n++) {
                    int index = n;
                    jobs[index] = tasks.submit(() -> {
                        ready.countDown();
                        release.await();
                        started[index] = System.nanoTime();
                        logins[index].send(payloads[index]);
                        submitted[index] = System.nanoTime();
                        return null;
                    });
                }
                if (!ready.await(30, TimeUnit.SECONDS)) throw new IOException("Login barrier timeout");
            } catch (Exception | Error problem) {
                tasks.shutdownNow();
                throw problem;
            }
            long signal = System.nanoTime();
            release.countDown();
            for (var job : jobs) job.get();
            System.out.printf(Locale.ROOT, "LOGIN_RELEASE participants=%d lastStartMs=%.3f lastSubmitMs=%.3f%n",
                    players, (Arrays.stream(started).max().orElseThrow() - signal) / 1e6,
                    (Arrays.stream(submitted).max().orElseThrow() - signal) / 1e6);
            return started;
        }
    }

    @Override public void close() {
        if (sockets == null) return;
        for (Socket socket : sockets) {
            if (socket != null) {
                try { socket.close(); } catch (IOException ignored) {}
            }
        }
    }

    // 等待密码验证不能占用选角额度，避免尚在认证的低编号角色阻塞所有后来者。
    void awaitAuthentication(int id) throws IOException {
        var login = logins[id - 1];
        var response = receive(login, SendOpcode.LOGIN_STATUS);
        if (response.remaining() < 10 || response.getInt() != 0 || response.getShort() != 0 || response.getInt() != id) {
            throw new IOException("Isolated login failed for actor " + id);
        }
        receive(login, SendOpcode.CLIENT_CONFIG);
    }

    // 一份额度从发 CHAR_SELECT 一直保留到收到并校验本人的 SET_FIELD。
    void withEntryPermit(Callable<Void> action) throws Exception {
        requests.acquire();
        try {
            peak.accumulateAndGet(active.incrementAndGet(), Math::max);
            action.call();
        } finally {
            active.decrementAndGet();
            requests.release();
        }
    }

    int peakRequests() {
        return peak.get();
    }

    byte[] select(int id) throws IOException {
        var login = logins[id - 1];
        try (Socket socket = sockets[id - 1]) {
            var select = OutPacket.create(RecvOpcode.CHAR_SELECT);
            select.writeInt(id);
            ascii(select, "02-00-00-00-00-01");
            ascii(select, "020000000001_01020304");
            login.send(select);
            var address = receive(login, SendOpcode.SERVER_IP);
            if (address.remaining() < 12 || address.getShort() != 0 || address.getInt() != 0x0100007f
                    || Short.toUnsignedInt(address.getShort()) != channelPort || address.getInt() != id) {
                throw new IOException("Wrong character or channel for actor " + id);
            }
            var request = OutPacket.create(RecvOpcode.PLAYER_LOGGEDIN);
            request.writeInt(id);
            return request.getBytes();
        }
    }

    /** 每个频道仅在本连接的 NIO 线程消费进图帧，跨线程通过两个阶段的完成信号发布。 */
    static final class Field {
        private final int id, players;
        private final BitSet seen;
        private boolean entered, complete;
        private int frames, spawns;

        Field(int id, int players) {
            if (id < 1 || id > players || players > 1000) throw new IllegalArgumentException();
            this.id = id;
            this.players = players;
            seen = new BitSet(players + 1);
        }

        void accept(byte[] plain) throws IOException {
            if (complete || plain.length < 2) throw new IOException("Unexpected field frame for actor " + id);
            var packet = ByteBuffer.wrap(plain).order(ByteOrder.LITTLE_ENDIAN);
            int opcode = Short.toUnsignedInt(packet.getShort());
            if (opcode == SendOpcode.SET_FIELD.getValue()) {
                // getCharInfo: 频道、两个 1、保留字、三个随机数，随后 -1、0 和首项角色 ID。
                // 同操作码的换图包不含完整角色数据，不能用作进图凭证。
                if (entered || plain.length < 35 || packet.getInt(2) != 0 || plain[6] != 1 || plain[7] != 1
                        || packet.getShort(8) != 0 || packet.getLong(22) != -1L || plain[30] != 0
                        || packet.getInt(31) != id) throw new IOException("Wrong SET_FIELD for actor " + id);
                entered = true;
            } else if (opcode == SendOpcode.REMOVE_PLAYER_FROM_MAP.getValue()) {
                // 夹具所有参与者都应在线同图直到战斗结束。曾经见过但已经离开不能算入图完成。
                throw new IOException("Player removed during field entry for actor " + id);
            } else if (opcode == SendOpcode.SPAWN_PLAYER.getValue()) {
                // 登录处理器先发送本人 SET_FIELD，再把本人加入地图接收者。同一频道的 FIFO 不可逆序。
                if (!entered) throw new IOException("SPAWN_PLAYER before SET_FIELD for actor " + id);
                if (packet.remaining() < 4) throw new IOException("Short SPAWN_PLAYER for actor " + id);
                int other = packet.getInt();
                if (other < 1 || other > players || other == id) {
                    throw new IOException("Unexpected SPAWN_PLAYER " + other + " for actor " + id);
                }
                if (seen.get(other)) throw new IOException("Duplicate SPAWN_PLAYER " + other + " for actor " + id);
                seen.set(other);
                spawns++;
            } else if (opcode == SendOpcode.CLIENT_CONFIG.getValue()) {
                if (!entered || spawns != players - 1 || seen.cardinality() != players - 1) {
                    throw new IOException("Incomplete field for actor " + id + " entered=" + entered
                            + " uniqueSpawns=" + seen.cardinality() + " expected=" + (players - 1));
                }
                complete = true;
            } else if (opcode == SendOpcode.MAGIC_ATTACK.getValue() || opcode == SendOpcode.SHOW_MONSTER_HP.getValue()) {
                throw new IOException("Combat before field barrier for actor " + id);
            }
            // 进图附带属性、地图对象、提示等其他帧，均不能计入战斗样本。
            frames++;
        }

        boolean entered() { return entered; }
        boolean complete() { return complete; }
        int uniqueSpawns() { return seen.cardinality(); }
        int spawns() { return spawns; }
        int frames() { return frames; }
    }

    private static ByteBuffer receive(Encrypted083Peer wire, SendOpcode expected) throws IOException {
        ByteBuffer input = ByteBuffer.wrap(wire.receive()).order(ByteOrder.LITTLE_ENDIAN);
        if (input.remaining() < 2 || Short.toUnsignedInt(input.getShort()) != expected.getValue()) {
            throw new IOException("Expected " + expected + " in isolated login");
        }
        return input;
    }
}
