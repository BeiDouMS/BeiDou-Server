package org.gms.client;

import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.OutPacket;
import org.gms.net.packet.Packet;

/** 只同步装备结算阶段额外产生的宝珠增量。属性面板在本地另加总智力。 */
record SoulPanelStats(int str, int dex, int intelligence, int luk, int hp, int mp, int attack, int magic) {
    static final SoulPanelStats NONE = new SoulPanelStats(0, 0, 0, 0, 0, 0, 0, 0);

    static SoulPanelStats delta(int str, int dex, int intelligence, int luk, int hp, int mp,
                                int attack, int magicIncludingInt) {
        return new SoulPanelStats(str, dex, intelligence, luk, hp, mp, attack, magicIncludingInt - intelligence);
    }

    /** 0x176 零条目独立更新，不重复下发套装全集。 */
    Packet packet() {
        OutPacket p = OutPacket.create(SendOpcode.SET_ITEM_SKILL_BONUS);
        p.writeShort(0);
        p.writeByte(0xB1);
        p.writeInt(str);
        p.writeInt(dex);
        p.writeInt(intelligence);
        p.writeInt(luk);
        p.writeInt(hp);
        p.writeInt(mp);
        p.writeInt(attack);
        p.writeInt(magic);
        return p;
    }
}
