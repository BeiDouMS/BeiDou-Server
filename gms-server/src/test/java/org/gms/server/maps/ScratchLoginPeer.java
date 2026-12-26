package org.gms.server.maps;

import org.gms.net.opcodes.RecvOpcode;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.OutPacket;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** 只支持父进程为本轮随机隔离库创建的角色。协议地址只校验，绝不跟随服务器重定向。 */
final class ScratchLoginPeer {
    private final int loginPort;
    private final int channelPort;
    private final String secret;

    ScratchLoginPeer(String line) throws IOException {
        String[] fields = line.split(" ");
        if (fields.length != 4 || !"FIXTURE".equals(fields[0]) || !fields[3].matches("[A-Za-z0-9_-]{32}")) {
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

    void select(int id) throws IOException {
        try (Socket socket = new Socket()) {
            socket.setSoTimeout(30000);
            socket.setTcpNoDelay(true);
            socket.connect(new InetSocketAddress("127.0.0.1", loginPort), 5000);
            var login = new Encrypted083Peer(socket);
            var request = OutPacket.create(RecvOpcode.LOGIN_PASSWORD);
            ascii(request, "actor" + id);
            ascii(request, secret);
            request.writeBytes(new byte[6]);
            request.writeBytes(new byte[]{1, 2, 3, 4});
            login.send(request);
            var response = receive(login, SendOpcode.LOGIN_STATUS);
            if (response.remaining() < 10 || response.getInt() != 0 || response.getShort() != 0 || response.getInt() != id) {
                throw new IOException("Isolated login failed for actor " + id);
            }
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
