package org.gms.net.server.channel.handlers;

import org.gms.client.Client;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.service.VCoreRune;

/** 0x3773. The final, fourth direction resolves the attempt. There is no claim opcode. */
public final class VCoreRuneHandler extends AbstractPacketHandler {
    @Override
    public void handlePacket(InPacket packet, Client client) {
        if (client == null || !client.tryacquireClient()) return;
        try {
            var chr = client.getPlayer();
            if (chr == null) return;
            VCoreRune.Request request = null;
            if (packet != null && packet.available() == 15) {
                request = new VCoreRune.Request(packet.readByte() & 255, packet.readInt(), packet.readInt(),
                        packet.readInt(), packet.readByte() & 255, packet.readByte() & 255);
            }
            VCoreRune.handle(chr, request);
        } finally {
            client.releaseClient();
        }
    }
}
