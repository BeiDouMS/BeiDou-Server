package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.server.setitem.SetItemManager;

/**
 * 套装展示文案请求（Recv 0x177，2026-11-18）。
 * 客户端悬停套装装备时按需请求某 setId 的展示文案，服务端回 0x176 单条。
 * 逻辑照 xy 分支同名 handler，适配 s9（无 combat.stat 依赖）。
 */
public final class SetItemBonusRequestHandler extends AbstractPacketHandler {
    @Override
    public void handlePacket(InPacket p, Client c) {
        Character chr = c.getPlayer();
        if (chr == null || p.available() < 4) {
            return;
        }
        SetItemManager.sendSetBonusPacket(chr, p.readInt());
    }
}
