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
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/** 只支持父进程为本轮随机隔离库创建的角色。协议地址只校验，绝不跟随服务器重定向。 */
final class ScratchLoginPeer implements AutoCloseable {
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
            socket.setSoTimeout(30000);
            socket.setTcpNoDelay(true);
            socket.connect(new InetSocketAddress("127.0.0.1", loginPort), 5000);
            logins[index] = new Encrypted083Peer(socket);
            var request = OutPacket.create(RecvOpcode.LOGIN_PASSWORD);
            ascii(request, "actor" + id);
            ascii(request, secret);
            request.writeBytes(new byte[6]);
            request.writeBytes(new byte[]{1, 2, 3, 4});
            payloads[index] = request.getBytes();
            socket.setSoTimeout(900000);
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

    void select(int id) throws IOException {
        var login = logins[id - 1];
        try (Socket socket = sockets[id - 1]) {
            var response = receive(login, SendOpcode.LOGIN_STATUS);
            if (response.remaining() < 10 || response.getInt() != 0 || response.getShort() != 0 || response.getInt() != id) {
                throw new IOException("Isolated login failed for actor " + id);
            }
            socket.setSoTimeout(30000);
            receive(login, SendOpcode.CLIENT_CONFIG);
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
        }
    }

    void enter(Encrypted083Peer channel, int id) throws IOException {
        var request = OutPacket.create(RecvOpcode.PLAYER_LOGGEDIN);
        request.writeInt(id);
        channel.send(request);
        receive(channel, SendOpcode.CLIENT_CONFIG);
    }

    private static ByteBuffer receive(Encrypted083Peer wire, SendOpcode expected) throws IOException {
        ByteBuffer input = ByteBuffer.wrap(wire.receive()).order(ByteOrder.LITTLE_ENDIAN);
        if (input.remaining() < 2 || Short.toUnsignedInt(input.getShort()) != expected.getValue()) {
            throw new IOException("Expected " + expected + " in isolated login");
        }
        return input;
    }
}
