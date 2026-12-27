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
import org.gms.client.inventory.PetPickupRules;
import org.gms.client.inventory.PetPickupRules.Rule;
import org.gms.net.AbstractPacketHandler;
import org.gms.net.packet.InPacket;
import org.gms.server.maps.MapItem;
import org.gms.server.maps.MapObject;
import org.gms.util.I18nUtil;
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
    private static final PetLootTrace trace = PetLootTrace.local();

    public enum PickupResult {
        PET_STATE, NOT_FOUND, ITEM_RULE, RANGE, FLOOR, BUSY, TOO_YOUNG, OWNERSHIP,
        TAKEN, PERSONAL, STALE, RECHECK, INVENTORY_FULL, ADD_FAILED, QUEST, SETTLED
    }

    // 记录请求结果而非修改客户端协议。只留用于和客户端对账的掉落编号与相对距离。
    public static void traceSettlement(Character chr, int slot, MapItem item, PickupResult result) {
        if (item != null) record(chr, slot, item.getObjectId(), item, result);
    }

    private static void record(Character chr, int slot, int oid, MapItem item, PickupResult result) {
        try {
            long now = System.currentTimeMillis();
            if (!trace.acquire(chr.getId(), now)) return;
            Pet pet = slot >= 0 && slot < 3 ? chr.getPet(slot) : null;
            Point feet = pet == null ? null : pet.getPos();
            Point landing = item == null ? null : item.getPosition();
            boolean positioned = feet != null && landing != null;
            int radius = pet == null ? 0 : PetPickupRange.radius(chr, PetPickupRules.current().forItem(pet.getItemId()));
            log.info(I18nUtil.getLogMessage("PetLoot.result"), oid, chr.getMapId(), result,
                    positioned ? feet.x - landing.x : "-", positioned ? feet.y - landing.y : "-",
                    radius, item == null ? -1 : now - item.getDropTime());
        } catch (RuntimeException ignored) {
            // 诊断配置和日志不可用时不影响原有收包、结算或解锁。
        }
    }

    @Override
    public final void handlePacket(InPacket p, Client c) {
        Character chr = c.getPlayer();

        int petId = p.readInt();
        byte slot = chr.getPetIndex(petId);
        Pet pet = chr.getPet(slot);
        if (pet == null || pet.getUniqueId() != petId || !pet.isSummoned() || !chr.isAlive() || chr.isChangingMaps()) {
            if (p.available() >= 17) {
                p.skip(13);
                record(chr, slot, p.readInt(), null, PickupResult.PET_STATE);
            }
            c.sendPacket(PacketCreator.enableActions());
            return;
        }

        p.skip(13);
        int oid = p.readInt();
        MapObject drop = chr.getMap().getMapObject(oid);
        if (!(drop instanceof MapItem item)) {
            record(chr, slot, oid, null, PickupResult.NOT_FOUND);
            c.sendPacket(PacketCreator.enableActions());
            return;
        }
        Rule rule = PetPickupRules.current().forItem(pet.getItemId());
        if (!canCollect(chr, slot, petId, item, rule)) {
            record(chr, slot, oid, item, PickupResult.ITEM_RULE);
            c.sendPacket(PacketCreator.enableActions());
            return;
        }
        PickupResult rejection = checkPetPickupDistance(chr, pet, item, rule);
        if (rejection != null) {
            record(chr, slot, oid, item, rejection);
            c.sendPacket(PacketCreator.enableActions());
            return;
        }

        // 归属、掉落保护期、背包空间与实际结算仍由通用拾取流程处理。
        chr.pickupPetItem(item, slot, petId);
    }

    static boolean canCollect(Character chr, byte slot, int petId, MapItem item) {
        return canCollect(chr, slot, petId, item, PetPickupRules.ORDINARY);
    }

    static boolean canCollect(Character chr, byte slot, int petId, MapItem item, Rule rule) {
        // 与掉落包的宠物可拾取标志一致，玩家主动丢弃的金币和道具由玩家手动捡回。
        if (item.isPlayerDrop()) return false;
        boolean mesos = item.getMeso() > 0;
        if (!rule.allows(mesos)) return false;
        if (!rule.premium() && !(mesos ? chr.isEquippedMesoMagnet(slot) : chr.isEquippedItemPouch(slot))) return false;
        if (!mesos) {
            var object = item.getItem();
            if (object == null) return false;
            long expiration = object.getExpiration();
            if (expiration > 0 && expiration <= System.currentTimeMillis()) return false;
        }
        int key = mesos ? Integer.MAX_VALUE : item.getItemId();
        return !chr.isEquippedPetItemIgnore(slot) || !chr.getExcludedForPet(petId).contains(key);
    }

    /** 等待掉落锁后不能再使用入包时的规则与装备快照。 */
    public static boolean canSettle(Character chr, Pet pet, byte slot, MapItem item) {
        Rule rule = PetPickupRules.current().forItem(pet.getItemId());
        if (!canCollect(chr, slot, pet.getUniqueId(), item, rule)) return false;
        return distanceRejection(chr, pet.getPos(), item.getPosition(), rule) == null;
    }

    private PickupResult checkPetPickupDistance(Character chr, Pet pet, MapObject ob, Rule rule) {
        Point itemPos = ob.getPosition();
        Point petPos = pet.getPos();
        if (itemPos == null || petPos == null) return PickupResult.RANGE;
        long diffX = Math.abs((long) petPos.x - itemPos.x);
        long diffY = Math.abs((long) petPos.y - itemPos.y);

        // 全图真空：远超正常拾取范围，直接判定为作弊
        if (diffX > 800 || diffY > 600) {
            AutobanFactory.PET_ITEM_VAC.addPoint(chr.getAutoBanManager(),
                    "宠物" + pet.getName() + "地图ID：" + chr.getMapId() + "距离物品: " + diffX + " " + diffY);
            log.warn("宠物{}地图ID：{}距离物品: {} {}", pet.getName(), chr.getMapId(), diffX, diffY);
            return PickupResult.RANGE;
        }

        // 短距真空：距离略超正常范围，但未到全图级别
        if (diffX > 400 || diffY > 400) {
            AutobanFactory.PET_SHORT_ITEM_VAC.addPoint(chr.getAutoBanManager(),
                    "宠物" + pet.getName() + "地图ID：" + chr.getMapId() + "距离物品: " + diffX + " " + diffY);
            log.warn("宠物{}地图ID：{}距离物品: {} {}", pet.getName(), chr.getMapId(), diffX, diffY);
            return PickupResult.RANGE;
        }

        return distanceRejection(chr, petPos, itemPos, rule);
    }

    static PickupResult distanceRejection(Character chr, Point petPos, Point itemPos, Rule rule) {
        int radius = PetPickupRange.radius(chr, rule);
        if (!PetPickupRange.contains(petPos, itemPos, radius, rule.maxDy())) return PickupResult.RANGE;
        if (!PetPickupRange.sameFloor(chr.getMap().getFootholds(), petPos, itemPos, rule.maxDy())) return PickupResult.FLOOR;
        return null;
    }
}
