package org.gms.server.maps;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.socket.SocketChannel;
import org.gms.client.Client;
import org.gms.constants.net.ServerConstants;
import org.gms.net.encryption.ClientCyphers;
import org.gms.net.encryption.InitializationVector;
import org.gms.net.encryption.MapleAESOFB;
import org.gms.net.encryption.MapleCustomEncryption;
import org.gms.net.encryption.PacketCodec;
import org.gms.net.encryption.protocol.ProtocolConstants;
import org.gms.net.encryption.protocol.ProtocolFactory;
import org.gms.net.packet.Packet;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.net.ProtocolException;
import java.net.Socket;
import java.util.Objects;

/**
 * 仅供隔离回环联测。服务端使用原生握手与 PacketCodec，测试客户端只根据线上收到的
 * hello 建立独立状态，不直接读取服务器的会话对象。每端一读一写，Socket 由场景统一关闭。
 */
final class Encrypted083Peer {
    private static final int MAX_LENGTH = 0xffff;
    // 三目标五段攻击广播在长伤害模式下为 221 字节，按连接和长度复用。
    private static final int REUSE_LIMIT = 256;

    /** 每个服务端连接必须单独创建。注册 channel 后、发出任何游戏包前发送 hello。 */
    static final class Handshake {
        private final InitializationVector send = InitializationVector.generateSend();
        private final InitializationVector receive = InitializationVector.generateReceive();
        private final ProtocolFactory factory = new ProtocolFactory(ClientCyphers.of(send, receive));
        private final PacketCodec codec = new PacketCodec(factory);
        private boolean sent;

        PacketCodec codec() {
            return codec;
        }

        void hello(SocketChannel channel, Client client) {
            if (sent || !channel.isRegistered() || !channel.isActive()
                    || channel.pipeline().context(codec) == null
                    || !channel.localAddress().getAddress().isLoopbackAddress()
                    || !channel.remoteAddress().getAddress().isLoopbackAddress()) {
                throw new IllegalStateException("Expected a fresh loopback channel with its own PacketCodec");
            }
            sent = true;
            factory.getProtocol(ServerConstants.VERSION)
                    .writeInitialUnencryptedHelloPacket(channel, send, receive, client);
        }
    }

    private final DataInputStream input;
    private final BufferedOutputStream output;
    private final MapleAESOFB inbound;
    private final MapleAESOFB outbound;
    private final byte[][] small = new byte[REUSE_LIMIT + 1][];

    Encrypted083Peer(Socket remote) throws IOException {
        if (!remote.isConnected() || remote.isClosed() || remote.getSoTimeout() <= 0
                || !remote.getLocalAddress().isLoopbackAddress() || !remote.getInetAddress().isLoopbackAddress()) {
            throw new IllegalArgumentException("Expected a connected loopback socket with a read timeout");
        }
        input = new DataInputStream(new BufferedInputStream(remote.getInputStream(), 8192));
        output = new BufferedOutputStream(remote.getOutputStream(), 512);
        if (Short.reverseBytes(input.readShort()) != 14
                || Short.reverseBytes(input.readShort()) != ProtocolConstants.GMS_V83
                || ServerConstants.VERSION != ProtocolConstants.GMS_V83
                || Short.reverseBytes(input.readShort()) != 1 || input.readUnsignedByte() != '1') {
            throw new ProtocolException("Unexpected 083 hello");
        }

        // 生产类没有接收 byte[] 的构造器。只复用向量容器，四字节全部由 hello 覆盖。
        var serverReceive = InitializationVector.generateReceive();
        var serverSend = InitializationVector.generateSend();
        input.readFully(serverReceive.getBytes());
        input.readFully(serverSend.getBytes());
        if (input.readUnsignedByte() != 8) throw new ProtocolException("Unexpected 083 locale");
        var cyphers = ClientCyphers.of(serverSend, serverReceive);
        inbound = cyphers.getSendCypher();
        outbound = cyphers.getReceiveCypher();
    }

    void send(Packet plain) throws IOException {
        send(plain.getBytes());
    }

    /** 客户端发送方向对应服务端 PacketDecoder。原始数据永不交给原地变换的组件。 */
    void send(byte[] plain) throws IOException {
        var frame = encode(plain);
        try {
            frame.readBytes(output, frame.readableBytes());
            output.flush();
        } finally {
            frame.release();
        }
    }

    ByteBuf encode(byte[] plain) throws IOException {
        Objects.requireNonNull(plain);
        if (plain.length < 2 || plain.length > MAX_LENGTH) throw new ProtocolException("Invalid 083 frame size");
        byte[] bytes = plain.clone();
        byte[] header = outbound.getPacketHeader(bytes.length);
        MapleCustomEncryption.encryptData(bytes);
        outbound.crypt(bytes);
        return Unpooled.wrappedBuffer(header, bytes);
    }

    /** 返回独立明文，包含 2 字节操作码，不含 4 字节传输头。 */
    byte[] receive() throws IOException {
        return read(false);
    }

    /** 高频压测读取。返回值只能在下一次读取前使用，不可排队或交给其他线程。 */
    byte[] receiveReusable() throws IOException {
        return read(true);
    }

    private byte[] read(boolean reuse) throws IOException {
        byte[] bytes = buffer(length(input.readInt()), reuse);
        input.readFully(bytes);
        return decode(bytes);
    }

    /** 累积区未收齐一帧时保持游标和协议状态不变。 */
    byte[] tryReceive(ByteBuf input) throws IOException {
        if (input.readableBytes() < 4) return null;
        int length = length(input.getInt(input.readerIndex()));
        if (input.readableBytes() < 4 + length) return null;
        byte[] bytes = buffer(length, true);
        input.skipBytes(4).readBytes(bytes);
        return decode(bytes);
    }

    private int length(int header) throws ProtocolException {
        if (!inbound.isValidHeader(header)) throw new ProtocolException("Unexpected 083 frame header");
        int length = MapleAESOFB.getPacketLength(header);
        if (length < 2 || length > MAX_LENGTH) throw new ProtocolException("Invalid 083 frame size");
        return length;
    }

    private byte[] buffer(int length, boolean reuse) {
        byte[] bytes;
        if (reuse && length <= REUSE_LIMIT) {
            bytes = small[length];
            if (bytes == null) small[length] = bytes = new byte[length];
        } else {
            bytes = new byte[length];
        }
        return bytes;
    }

    private byte[] decode(byte[] bytes) {
        inbound.crypt(bytes);
        MapleCustomEncryption.decryptData(bytes);
        return bytes;
    }
}
