package org.gms.server.maps;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.codec.ByteToMessageDecoder;
import org.gms.net.opcodes.SendOpcode;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;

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
    private final AtomicLongArray sentAt, replied;
    private final long[] sendLag;
    private final AtomicLongArray writes;
    private long start;
    private int sent, previous;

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
        warmup = args.length > 10 ? number(args[10], 0, rounds - 1) : 0;
        if (!"true".equals(args[7]) && !"false".equals(args[7])) throw new IllegalArgumentException("longLines");
        skills = new EncryptedSkillScene(new int[]{Integer.parseInt(args[4]), Integer.parseInt(args[5]),
                Integer.parseInt(args[6])}, Boolean.parseBoolean(args[7]));
        received = new CountDownLatch(players);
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
                if (line.equals("CLOSE")) return;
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

    private void openChannels(ScratchLoginPeer login) throws Exception {
        var endpoint = new InetSocketAddress("127.0.0.1", port);
        var latencies = new long[players];
        long began = System.nanoTime();
        long[] started = login == null ? null : login.submitTogether(players);
        for (int id = 1; id <= players + slow; id++) {
            check();
            if (login != null && id <= players) login.select(id);
            var socket = SocketChannel.open().socket();
            sockets.add(socket);
            if (id > players) socket.setReceiveBufferSize(1024);
            socket.setTcpNoDelay(true);
            socket.setSoTimeout(15000);
            socket.connect(endpoint, 5000);
            var wire = new Encrypted083Peer(socket);
            // 观察连接握手后不读游戏包，由服务端验证有界队列将它们关闭。
            if (id > players) continue;
            if (login != null) {
                login.enter(wire, id);
                latencies[id - 1] = System.nanoTime() - started[id - 1];
                if (id % 100 == 0) System.out.println("LOGIN_PROGRESS completed=" + id);
            }
            var peer = new Receiver(id, wire, new NioSocketChannel(socket.getChannel()));
            peers.add(peer);
            peer.channel.pipeline().addLast(peer);
            group.register(peer.channel).sync();
        }
        if (login != null) {
            System.out.printf(Locale.ROOT, "LOGIN_DONE selected=%d entered=%d elapsedMs=%.3f %s%n", players, players,
                    (System.nanoTime() - began) / 1e6, MapleMapSustainedCombatTest.Metrics.percentiles("login", latencies));
        }
    }

    private void run() throws Exception {
        Thread.ofPlatform().daemon().name("load-control").start(this::readControl);
        open();
        System.out.printf(Locale.ROOT, "LOAD_READY players=%d slow=%d rounds=%d rateDivisor=%d warmup=%d readerThreads=%d%n",
                players, slow, rounds, divisor, warmup, threads);
        System.out.flush();
        String go = control();
        if (!go.startsWith("GO_AFTER ")) throw new IOException("Missing start time");
        long delayMs = Long.parseLong(go.substring(9).trim());
        if (delayMs < 0 || delayMs > 60000) throw new IOException("Stale start time");
        start = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(delayMs);
        long progress = start + 30 * SECOND;
        long period = divisor * SECOND;
        for (int index = 0; index < sendLag.length; index++) {
            int round = index / players;
            int slot = index % players;
            long due = start + period * round + period * slot / players;
            long now;
            while ((now = System.nanoTime()) < due) {
                check();
                if (!commands.isEmpty()) throw new IOException("Stopped by parent");
                if (now >= progress) {
                    progress();
                    progress += 30 * SECOND;
                }
                long remaining = due - now;
                if (remaining > 80000) LockSupport.parkNanos(Math.min(remaining - 40000, 100_000_000L));
                else Thread.onSpinWait();
            }
            check();
            var peer = peers.get(slot);
            var frame = peer.wire.encode(skills.request(slot + 1, round));
            long time = System.nanoTime();
            sentAt.set(index, time);
            sendLag[index] = time - due;
            int sequence = index;
            peer.channel.writeAndFlush(frame).addListener(write -> {
                if (writes != null) writes.set(sequence, Math.max(1L, System.nanoTime() - time));
                if (!write.isSuccess()) failure.compareAndSet(null, write.cause());
            });
            sent++;
            if (time >= progress) {
                progress();
                progress += 30 * SECOND;
            }
        }
        long sentEnd = System.nanoTime();
        while (!received.await(50, TimeUnit.MILLISECONDS)) {
            check();
            if (!commands.isEmpty()) throw new IOException("Stopped by parent");
            long now = System.nanoTime();
            if (now >= progress) {
                progress();
                progress += 30 * SECOND;
            }
            if (now - sentEnd > 180 * SECOND) throw new IOException("Missing replies for " + received.getCount());
        }
        long end = System.nanoTime();
        check();
        skills.verifyClientEnd(players, rounds);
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
        if (writes != null) SplitTiming.reportClient(sendLag, replied, writes);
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

    private long frames() {
        long total = 0;
        for (var peer : peers) total += peer.frames;
        return total;
    }

    private void progress() {
        System.out.printf(Locale.ROOT, "LOAD_PROGRESS elapsedMs=%.3f sent=%d frames=%d %s %s%n",
                (System.nanoTime() - start) / 1e6, sent, frames(),
                metric("recentHpReply", previous, true, true), metric("recentSendLag", previous, false, true));
        System.out.flush();
        previous = sent;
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
        group.shutdownGracefully(0, 10, TimeUnit.SECONDS).sync();
    }

    private static int intLE(byte[] packet, int p) {
        return packet[p] & 255 | (packet[p + 1] & 255) << 8 | (packet[p + 2] & 255) << 16 | packet[p + 3] << 24;
    }

    /** 每个连接始终在自己的 NIO 循环上验包，不保留广播明文或数十亿条逐帧时间戳。 */
    private final class Receiver extends ByteToMessageDecoder {
        private final int id;
        private final Encrypted083Peer wire;
        private final NioSocketChannel channel;
        private final int[] attacks = new int[players + 1];
        private final int expected = rounds * (players + 3);
        private int stats, hp, mask;
        private volatile int frames;

        Receiver(int id, Encrypted083Peer wire, NioSocketChannel channel) {
            this.id = id;
            this.wire = wire;
            this.channel = channel;
        }

        @Override protected void decode(ChannelHandlerContext context, ByteBuf input, List<Object> output)
                throws IOException {
            byte[] plain = wire.tryReceive(input);
            if (plain == null) return;
            int opcode = plain[0] & 255 | (plain[1] & 255) << 8;
            if (opcode == SendOpcode.MAGIC_ATTACK.getValue()) {
                int actor = intLE(plain, 2);
                if (actor < 1 || actor > players || actor == id || attacks[actor] >= rounds) {
                    throw new IOException("Unexpected attacker " + actor);
                }
                skills.verifyAttack(plain, actor, attacks[actor]++);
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
