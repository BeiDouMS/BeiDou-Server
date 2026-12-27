package org.gms.net.server.channel.handlers;

import org.gms.client.Client;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.server.hunt.HuntManager;
import org.gms.server.mobvac.MobVacManager;
import org.gms.server.hunt.HuntRules.Request;

/** 在线挂机私有控制包，v1 挂机 20 字节，v2 手动收珠 18 字节，角色及实际位置只从当前连接取。 */
public final class HuntAssistHandler extends AbstractPacketHandler {
    @Override
    public void handlePacket(InPacket packet, Client client) {
        // An explicit close only applies to the marker shown when the owner clicked.
        // The coordinates are a precondition, never a requested destination.
        if (packet.available() == 18) {
            if (packet.readUnsignedByte() != 2 || packet.readUnsignedByte() != 1) return;
            int mapId = packet.readInt();
            long started = packet.readLong();
            int x = packet.readShort(), y = packet.readShort();
            var player = client.getPlayer();
            var map = player == null ? null : player.getMap();
            if (map == null || map.getId() != mapId) return;
            synchronized (map) {
                var orb = MobVacManager.getSession(map);
                if (orb != null && player.getMap() == map && orb.getStartedAtMs() == started
                        && orb.getAnchorX() == x && orb.getAnchorY() == y && orb.getOwnerCharId() == player.getId())
                    MobVacManager.handleManualClose(client, player, map, orb);
            }
            return;
        }
        if (packet.available() < 20) return;
        int version = packet.readUnsignedByte();
        Request request = new Request(packet.available() == 19 ? version : 0,
                packet.readUnsignedByte(), packet.readUnsignedByte(), packet.readUnsignedByte(),
                packet.readInt(), packet.readInt(), packet.readInt(), packet.readInt());
        HuntManager.handle(client, request);
    }
}
