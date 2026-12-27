/*
 * ColoringPrismPackets - S->C 0x184 packets.
 *   resp 0 OPEN
 *   resp 1 DYE_LIST   short count * {int tintKey,int hue,int chroma,int bright}
 *   resp 2 DYE_MERGE  int charId + short count * {same entries}
 *   resp 3 RESULT     byte code, string message
 */
package org.gms.server.coloring;

import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.OutPacket;
import org.gms.net.packet.Packet;

import java.util.List;

public final class ColoringPrismPackets {
    public static final byte RESP_OPEN = 0;
    public static final byte RESP_DYE_LIST = 1;
    public static final byte RESP_DYE_MERGE = 2;
    public static final byte RESP_RESULT = 3;

    public static final byte RESULT_OK = 0;
    public static final byte RESULT_NO_PRISM = 1;
    public static final byte RESULT_INVALID_TARGET = 2;
    public static final byte RESULT_INVALID_TINT = 3;
    public static final byte RESULT_RESTORED = 4;

    private static final int MAX_ENTRIES = 256;

    private ColoringPrismPackets() {}

    public static Packet open() {
        OutPacket p = OutPacket.create(SendOpcode.COLORING_PRISM);
        p.writeByte(RESP_OPEN);
        return p;
    }

    public static Packet result(byte code, String message) {
        OutPacket p = OutPacket.create(SendOpcode.COLORING_PRISM);
        p.writeByte(RESP_RESULT);
        p.writeByte(code);
        p.writeString(message == null ? "" : message);
        return p;
    }

    public static Packet dyeList(int charId) {
        return build(RESP_DYE_LIST, charId, ColoringPrismStorage.get().loadByCharacter(charId));
    }

    public static Packet dyeMerge(int charId) {
        return build(RESP_DYE_MERGE, charId, ColoringPrismStorage.get().loadByCharacter(charId));
    }

    public static Packet dyeMerge(int charId, List<ColoringPrismDye> dyes) {
        return build(RESP_DYE_MERGE, charId, dyes);
    }

    private static Packet build(byte resp, int charId, List<ColoringPrismDye> dyes) {
        OutPacket p = OutPacket.create(SendOpcode.COLORING_PRISM);
        p.writeByte(resp);
        if (resp == RESP_DYE_MERGE) p.writeInt(charId);
        int count = 0;
        for (ColoringPrismDye d : dyes)
            if (!d.isIdentity() && count < MAX_ENTRIES) count++;
        p.writeShort((short) count);
        int written = 0;
        for (ColoringPrismDye d : dyes) {
            if (written >= count) break;
            if (d.isIdentity()) continue;
            p.writeInt(d.tintKey());
            p.writeInt(d.hue());
            p.writeInt(d.chroma());
            p.writeInt(d.bright());
            written++;
        }
        return p;
    }
}
