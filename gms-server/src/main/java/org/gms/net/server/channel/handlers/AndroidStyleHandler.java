package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.AndroidPair;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;

/** 机体装扮只改外观。请求不含目标角色，任何实例号都只能与本人的已穿装备比较。 */
public final class AndroidStyleHandler extends AbstractPacketHandler {
    @Override
    public void handlePacket(InPacket p, Client c) {
        Character owner = c.getPlayer();
        if (owner == null || owner.getClient() != c || owner.getMap() == null || owner.isAwayFromWorld()
                || owner.isChangingMaps() || p.available() != 21 || p.readByte() != 1) return;
        int template = p.readInt();
        long key = p.readLong();
        int before = p.readInt();
        int after = p.readInt();
        if (AndroidPair.change(owner, template, key, before, after)) {
            owner.refreshAndroidHeartState();
        } else {
            // 面板打开期间换装、旧值已过期或选择失效时只校正本人，不打扰同图观察者。
            owner.resyncAndroidAppearance(c);
        }
    }
}
