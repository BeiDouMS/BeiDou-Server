package org.gms.server.hunt;

import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.OutPacket;
import org.gms.server.hunt.HuntRules.Request;
import org.gms.server.mobvac.MobVacSession;

/** 本人回执。0x37A9 地图广播不能作为启动成功的依据。 */
final class HuntPackets {
    private HuntPackets() {}

    static OutPacket state(Request request, int op, int reason, int sessionId, int character,
                           int seconds, MobVacSession orb, int flags) {
        OutPacket out = OutPacket.create(SendOpcode.HUNT_ASSIST);
        out.writeByte(HuntRules.VERSION);
        out.writeByte(op);
        out.writeByte(request.mode());
        out.writeByte(reason);
        out.writeInt(request.requestId());
        out.writeInt(sessionId);
        out.writeInt(character);
        out.writeInt(request.mapId());
        out.writeInt(seconds);
        out.writeShort(orb == null ? 0 : orb.getAnchorX());
        out.writeShort(orb == null ? 0 : orb.getAnchorY());
        out.writeShort(orb == null ? 0 : orb.getGatherRadius());
        out.writeShort(flags);
        return out;
    }
}
