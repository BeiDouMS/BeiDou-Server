/*
	This file is part of the OdinMS Maple Story Server
    Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc>
		       Matthias Butz <matze@odinms.de>
		       Jan Christian Meyer <vimes@odinms.de>

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as
    published by the Free Software Foundation version 3 as published by
    the Free Software Foundation. You may not use, modify or distribute
    this program under any other version of the GNU Affero General Public
    License.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/
package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Pet;
import org.gms.net.packet.InPacket;
import org.gms.server.movement.AbsoluteLifeMovement;
import org.gms.server.movement.LifeMovementFragment;
import org.gms.util.PacketCreator;
import org.gms.exception.EmptyMovementException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.Point;
import java.util.List;

public final class MovePetHandler extends AbstractMovementPacketHandler {
    private static final Logger log = LoggerFactory.getLogger(MovePetHandler.class);
    // 2026-12-09: 单次 MOVE_PET 允许的最大位移（容纳原生 280px 超距瞬移 + 缓冲）。
    private static final int MAX_PET_STEP = 600;
    @Override
    public final void handlePacket(InPacket p, Client c) {
        int petId = p.readInt();
        p.readLong();
//        Point startPos = StreamUtil.readShortPoint(slea);
        List<LifeMovementFragment> res;

        try {
            res = parseMovement(p);
        } catch (EmptyMovementException e) {
            return;
        }
        Character player = c.getPlayer();
        byte slot = player.getPetIndex(petId);
        if (slot == -1) {
            return;
        }
        Pet pet = player.getPet(slot);
        if (pet == null || !pet.isSummoned() || pet.getUniqueId() != petId || player.isChangingMaps()) return;

        Point previous = pet.getPos();
        for (var fragment : res) {
            if (!(fragment instanceof AbsoluteLifeMovement absolute)) continue;
            Point next = absolute.getPosition();
            if (!canFollow(player, previous, next)) {
                log.warn("Pet move too far, drop. petId={} old={} new={} cid={}",
                        petId, previous, next, player.getId());
                c.sendPacket(PacketCreator.enableActions());
                return;
            }
            previous = next;
        }

        pet.updatePosition(res);
        player.getMap().broadcastMessage(player, PacketCreator.movePet(player.getId(), petId, slot, res), false);
    }

    static boolean canFollow(Character owner, Point previous, Point next) {
        if (previous == null || next == null) return false;
        if (near(previous, next, MAX_PET_STEP)) return true;
        // 同图传送需要跨越普通跟随步长，只允许从旧门附近回到主人当前落点附近。
        Point before = owner.getPetLootTeleportBeforePos();
        return before != null && near(previous, before, 280) && near(next, owner.getPosition(), 280);
    }

    private static boolean near(Point first, Point second, int limit) {
        return Math.abs((long) first.x - second.x) <= limit && Math.abs((long) first.y - second.y) <= limit;
    }
}
