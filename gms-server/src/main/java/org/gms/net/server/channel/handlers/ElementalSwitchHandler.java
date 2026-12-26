/*
 * This file is part of the OdinMS Maple Story Server
 * Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc>
 * Matthias Butz <matze@odinms.de>
 * Jan Christian Meyer <vimes@odinms.de>
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation version 3 as published by
 * the Free Software Foundation. You may not use, modify or distribute
 * this program under any other version of the GNU Affero General Public
 * License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.combat.element.ElementalEnchantService;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.scripting.npc.NPCScriptManager;
import org.gms.server.artisan.ArtisanWorkshop;
import org.gms.util.PacketCreator;

/** 左轮切换沿用原协议。旧快捷入口只打开工坊，写入和扣料均须由玩家另行确认。 */
public final class ElementalSwitchHandler extends AbstractPacketHandler {

    private static final byte ACTION_UNLOCK = 0;
    private static final byte ACTION_ENCHANT_SLOT = 1;
    private static final byte ACTION_CLEAR_SLOT = 2;

    private final boolean enchantAction;

    public ElementalSwitchHandler() {
        this(false);
    }

    public ElementalSwitchHandler(boolean enchantAction) {
        this.enchantAction = enchantAction;
    }

    @Override
    public void handlePacket(InPacket p, Client c) {
        final Character chr = c == null ? null : c.getPlayer();
        final ElementalEnchantService service = ElementalEnchantService.getInstance();
        if (chr == null || service == null || p.available() < 1) {
            return;
        }
        if (!enchantAction) {
            service.switchElement(chr, p.readByte());
            return;
        }
        byte action = p.readByte();
        if (action == ACTION_UNLOCK || action == ACTION_ENCHANT_SLOT || action == ACTION_CLEAR_SLOT) {
            if (ArtisanWorkshop.enabled() && chr.isAlive() && chr.isLoggedInWorld() && !chr.isChangingMaps()
                    && chr.getEventInstance() == null && c.getCM() == null) {
                NPCScriptManager.getInstance().start(c, 9031000, "xy083_element", chr);
            }
            return;
        }
        var snap = service.getSnapshot(chr);
        chr.sendPacket(PacketCreator.elementStateSync(snap, snap.getCdRemainMs()));
    }
}
