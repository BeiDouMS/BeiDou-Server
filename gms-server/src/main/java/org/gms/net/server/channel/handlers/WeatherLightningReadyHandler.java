package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;

/** 旧端不发 READY，不会收到新协议包或参与落雷判定。 */
public final class WeatherLightningReadyHandler extends AbstractPacketHandler {
    @Override
    public void handlePacket(InPacket p, Client c) {
        if (p.available() != 5 || p.readUnsignedByte() != 1) {
            return;
        }
        int mapId = p.readInt();
        Character chr = c.getPlayer();
        if (chr != null && chr.getMapId() == mapId) {
            chr.getWeatherLightning().ready(c, chr, mapId);
        }
    }
}
