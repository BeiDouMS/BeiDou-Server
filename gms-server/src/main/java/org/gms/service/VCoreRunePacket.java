package org.gms.service;

import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.OutPacket;
import org.gms.net.packet.Packet;

/** 0x3774. 41-byte body. Only an accepted owner receives the challenge. */
final class VCoreRunePacket {
    private VCoreRunePacket() {}

    /** op 7 is a visual only. No challenge, stone or reward state is sent to observers. */
    static Packet hit(int map, int owner, int type, int x, int y) {
        return encode(new VCoreRune.Reply(7, map, 0, owner, type, x, y, 0, "0000", 0, 0, 0, 0, 0, 0));
    }

    static Packet encode(VCoreRune.Reply data) {
        var p = OutPacket.create(SendOpcode.RUNE_STATE);
        p.writeByte(data.op());
        p.writeInt(data.mapId());
        p.writeInt(data.stone());
        p.writeInt(data.attempt());
        p.writeByte(data.type());
        p.writeShort(data.x());
        p.writeShort(data.y());
        p.writeByte(data.step());
        for (int i = 0; i < 4; i++) p.writeByte(data.pattern().charAt(i) - '0');
        p.writeInt(data.remaining());
        p.writeInt(data.cooldown());
        p.writeInt(data.buff());
        p.writeByte(data.buffType());
        p.writeByte(data.reason());
        p.writeInt(data.effect());
        return p;
    }
}
