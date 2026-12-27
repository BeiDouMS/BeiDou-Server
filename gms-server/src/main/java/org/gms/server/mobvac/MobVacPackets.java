package org.gms.server.mobvac;

import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.OutPacket;
import org.gms.net.packet.Packet;
import org.gms.server.life.Monster;

/**
 * 聚灵磁珠（地图吸怪）S→C 状态同步封包（Opcode：{@link SendOpcode#MOB_VAC_STATE} = 0x37A9）。
 *
 * <p>线格式契约（双端对齐）：
 * <pre>
 *   byte   active        // 1=本图吸怪激活, 0=关闭/清除
 *   int    mapId         // 当前地图 ID
 *   int    ownerCharId   // 开启者角色 ID（关闭时为 0）
 *   short  anchorX       // 安全锚点 X
 *   short  anchorY       // 安全锚点 Y
 *   short  anchorFh      // 安全锚点 foothold ID
 *   short  gatherRadius  // 聚怪活动半径（px）
 *   int    remainSec     // 剩余秒数：-1=不限时, 0=关闭/已结束, >0=倒计时秒
 *   string ownerName     // 开启者角色名（关闭时为空串）
 *   // active 追加 kind (1=完整, 2=重刷增量), long 首次使用时间, ushort 数量, int[] OID
 * </pre>
 */
public final class MobVacPackets {

    private MobVacPackets() {
    }

    public static Packet activeState(MobVacSession session, long nowMs, int[] eligible) {
        if (eligible.length > 8192) throw new IllegalArgumentException("Map roster too large");
        return state(session, nowMs, 1, eligible);
    }

    public static Packet spawned(MobVacSession session, int oid) {
        return state(session, System.currentTimeMillis(), 2, new int[]{oid});
    }

    private static Packet state(MobVacSession session, long nowMs, int kind, int[] eligible) {
        OutPacket out = OutPacket.create(SendOpcode.MOB_VAC_STATE);
        out.writeByte(1);
        out.writeInt(session.getMapId());
        out.writeInt(session.getOwnerCharId());
        out.writeShort((short) session.getAnchorX());
        out.writeShort((short) session.getAnchorY());
        out.writeShort((short) session.getAnchorFh());
        out.writeShort((short) session.getGatherRadius());
        out.writeInt(session.remainingSeconds(nowMs));
        out.writeString(session.getOwnerName() == null ? "" : session.getOwnerName());
        out.writeByte(kind);
        out.writeLong(session.getStartedAtMs());
        out.writeShort((short) eligible.length);
        for (int oid : eligible) out.writeInt(oid);
        return out;
    }

    /** Same header and action as MOVE_MONSTER, one absolute, stationary movement fragment. */
    public static Packet stationary(Monster mob, boolean possible, int action, int skill, int level, int option) {
        var position = mob.getPosition();
        OutPacket out = OutPacket.create(SendOpcode.MOVE_MONSTER);
        out.writeInt(mob.getObjectId());
        out.writeByte(0);
        out.writeBool(possible);
        out.writeByte(action);
        out.writeByte(skill);
        out.writeByte(level);
        out.writeShort(option);
        out.writePos(position);
        out.writeByte(1);
        out.writeByte(0);
        out.writePos(position);
        out.writeInt(0); // horizontal and vertical velocity
        out.writeShort(mob.getFh());
        out.writeByte(mob.getStance());
        out.writeShort(1);
        return out;
    }

    public static Packet inactiveState(int mapId) {
        OutPacket out = OutPacket.create(SendOpcode.MOB_VAC_STATE);
        out.writeByte(0);
        out.writeInt(mapId);
        out.writeInt(0);
        out.writeShort((short) 0);
        out.writeShort((short) 0);
        out.writeShort((short) 0);
        out.writeShort((short) 0);
        out.writeInt(0);
        out.writeString("");
        return out;
    }
}
