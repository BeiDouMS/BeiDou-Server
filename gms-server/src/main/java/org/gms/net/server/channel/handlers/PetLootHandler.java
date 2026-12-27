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
import org.gms.client.autoban.AutobanFactory;
import org.gms.client.inventory.Pet;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.server.maps.MapItem;
import org.gms.server.maps.MapObject;
import org.gms.util.PacketCreator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.*;

/**
 * @author TheRamon
 * @author Ronan
 */
public final class PetLootHandler extends AbstractPacketHandler {
    private static final Logger log = LoggerFactory.getLogger(PetLootHandler.class);

    @Override
    public final void handlePacket(InPacket p, Client c) {
        Character chr = c.getPlayer();

        int petId = p.readInt();
        byte slot = chr.getPetIndex(petId);
        Pet pet = chr.getPet(slot);
        if (pet == null || pet.getUniqueId() != petId || !pet.isSummoned() || !chr.isAlive() || chr.isChangingMaps()) {
            c.sendPacket(PacketCreator.enableActions());
            return;
        }

        p.skip(13);
        MapObject drop = chr.getMap().getMapObject(p.readInt());
        if (!(drop instanceof MapItem item) || !canCollect(chr, slot, petId, item)
                || !checkPetPickupDistance(chr, pet, item)) {
            c.sendPacket(PacketCreator.enableActions());
            return;
        }

        // 归属、掉落保护期、背包空间与实际结算仍由通用拾取流程处理。
        chr.pickupItem(item, slot);
    }

    static boolean canCollect(Character chr, byte slot, int petId, MapItem item) {
        // 与掉落包的宠物可拾取标志一致，玩家主动丢弃的金币和道具由玩家手动捡回。
        if (item.isPlayerDrop()) return false;
        boolean mesos = item.getMeso() > 0;
        if (mesos ? !chr.isEquippedMesoMagnet(slot) : !chr.isEquippedItemPouch(slot) || item.getItem() == null) {
            return false;
        }
        int key = mesos ? Integer.MAX_VALUE : item.getItemId();
        return !chr.isEquippedPetItemIgnore(slot) || !chr.getExcludedForPet(petId).contains(key);
    }

    private boolean checkPetPickupDistance(Character chr, Pet pet, MapObject ob) {
        Point itemPos = ob.getPosition();
        Point petPos = pet.getPos();
        // 原点也是正常地图坐标。收到召唤和过图位置之前不作拾取结算。
        if (itemPos == null || petPos == null) return false;

        // 传送补偿：玩家最近用过内传送门时，拾取参照点可取传送前玩家坐标
        // （等价于"宠物本应跟随到那里"），避免传送后捡旧掉落被误判为真空。
        Point beforePos = chr.getPetLootTeleportBeforePos();
        Point refPos = petPos;
        if (beforePos != null
                && Math.abs(petPos.x - chr.getPosition().x) > 800) {
            // 宠物明显滞后于传送后的玩家，才启用补偿点
            refPos = beforePos;
        }

        int diffX = Math.abs(refPos.x - itemPos.x);
        int diffY = Math.abs(refPos.y - itemPos.y);

        // 全图真空：远超正常拾取范围，直接判定为作弊
        if (diffX > 800 || diffY > 600) {
            AutobanFactory.PET_ITEM_VAC.addPoint(chr.getAutoBanManager(),
                    "宠物" + pet.getName() + "地图ID：" + chr.getMapId() + "距离物品: " + diffX + " " + diffY);
            log.warn("宠物{}地图ID：{}距离物品: {} {}", pet.getName(), chr.getMapId(), diffX, diffY);
            return false;
        }

        // 短距真空：距离略超正常范围，但未到全图级别
        if (diffX > 400 || diffY > 400) {
            AutobanFactory.PET_SHORT_ITEM_VAC.addPoint(chr.getAutoBanManager(),
                    "宠物" + pet.getName() + "地图ID：" + chr.getMapId() + "距离物品: " + diffX + " " + diffY);
            log.warn("宠物{}地图ID：{}距离物品: {} {}", pet.getName(), chr.getMapId(), diffX, diffY);
            return false;
        }

        return true;
    }
}
