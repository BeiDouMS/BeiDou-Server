package org.gms.net.server.channel.handlers;

import org.gms.client.Client;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.server.hunt.HuntManager;
import org.gms.server.hunt.HuntRules.Request;

/** 在线挂机私有控制包，20 字节固定载荷，角色及实际位置只从当前连接取。 */
public final class HuntAssistHandler extends AbstractPacketHandler {
    @Override
    public void handlePacket(InPacket packet, Client client) {
        if (packet.available() < 20) return;
        int version = packet.readUnsignedByte();
        Request request = new Request(packet.available() == 19 ? version : 0,
                packet.readUnsignedByte(), packet.readUnsignedByte(), packet.readUnsignedByte(),
                packet.readInt(), packet.readInt(), packet.readInt(), packet.readInt());
        HuntManager.handle(client, request);
    }
}
