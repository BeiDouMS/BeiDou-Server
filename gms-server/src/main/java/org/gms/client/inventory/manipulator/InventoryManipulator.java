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
package org.gms.client.inventory.manipulator;

import org.gms.client.BuffStat;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ModifyInventory;
import org.gms.client.inventory.Pet;
import org.gms.net.packet.Packet;
import org.gms.model.pojo.NewYearCardRecord;
import org.gms.config.GameConfig;
import org.gms.constants.id.ItemId;
import org.gms.constants.inventory.EquipSlot;
import org.gms.constants.inventory.ItemConstants;
import org.gms.util.I18nUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.server.CashTradeRules;
import org.gms.server.ItemInformationProvider;
import org.gms.server.StorageBag;
import org.gms.server.maps.MapleMap;
import org.gms.util.PacketCreator;

import java.awt.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/**
 * @author Matze
 * @author Ronan - improved check space feature and removed redundant object calls
 */
public class InventoryManipulator {
    private static final Logger log = LoggerFactory.getLogger(InventoryManipulator.class);

    public static boolean addById(Client c, int itemId, short quantity) {
        return addById(c, itemId, quantity, null, -1, -1);
    }

    public static boolean addById(Client c, int itemId, short quantity, long expiration) {
        return addById(c, itemId, quantity, null, -1, (byte) 0, expiration);
    }

    public static boolean addById(Client c, int itemId, short quantity, String owner, int petid) {
        return addById(c, itemId, quantity, owner, petid, -1);
    }

    public static boolean addById(Client c, int itemId, short quantity, String owner, int petid, long expiration) {
        return addById(c, itemId, quantity, owner, petid, (byte) 0, expiration);
    }

    public static boolean addById(Client c, int itemId, short quantity, String owner, int petid, short flag, long expiration) {
        Character chr = c.getPlayer();
        InventoryType type = ItemConstants.getInventoryType(itemId);

        Inventory inv = chr.getInventory(type);
        inv.lockInventory();
        try {
            return addByIdInternal(c, chr, type, inv, itemId, quantity, owner, petid, flag, expiration, false);
        } finally {
            inv.unlockInventory();
        }
    }

    private static boolean acceptsDefaultGrant(Item item) {
        return item.getFlag() == 0 && item.getExpiration() == -1
                && (item.getOwner() == null || item.getOwner().isEmpty());
    }

    /** 活动永久奖励不能修改已有物品的签名、期限或绑定状态。 */
    public static boolean addDefaultGrant(Client c, int itemId, short quantity) {
        Character chr = c.getPlayer();
        InventoryType type = ItemConstants.getInventoryType(itemId);
        Inventory inv = chr.getInventory(type);
        inv.lockInventory();
        try {
            return quantity > 0 && checkSpace(c, itemId, quantity, null, true)
                    && addByIdInternal(c, chr, type, inv, itemId, quantity, null, -1, (short) 0, -1, true);
        } finally {
            inv.unlockInventory();
        }
    }

    private static boolean addByIdInternal(Client c, Character chr, InventoryType type, Inventory inv, int itemId, short quantity, String owner, int petid, short flag, long expiration, boolean defaultGrant) {
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        if (!type.equals(InventoryType.EQUIP)) {
            short slotMax = ii.getSlotMax(c, itemId);
            List<Item> existing = inv.listById(itemId);
            if (!ItemConstants.isRechargeable(itemId) && petid == -1) {
                // 缺模板时上限为零，后面的拆堆循环无法扣减剩余数量。
                if (slotMax <= 0) return false;
                if (existing.size() > 0) { // first update all existing slots to slotMax
                    Iterator<Item> i = existing.iterator();
                    while (quantity > 0) {
                        if (i.hasNext()) {
                            Item eItem = i.next();
                            short oldQ = eItem.getQuantity();
                            if (oldQ < slotMax && (defaultGrant ? acceptsDefaultGrant(eItem)
                                    : (eItem.getOwner().equals(owner) || owner == null) && eItem.getFlag() == flag)) {
                                short newQ = (short) Math.min(oldQ + quantity, slotMax);
                                quantity -= (newQ - oldQ);
                                eItem.setQuantity(newQ);
                                eItem.setExpiration(expiration);
                                c.sendPacket(PacketCreator.modifyInventory(true, Collections.singletonList(new ModifyInventory(1, eItem))));
                            }
                        } else {
                            break;
                        }
                    }
                }
                boolean sandboxItem = (flag & ItemConstants.SANDBOX) == ItemConstants.SANDBOX;
                while (quantity > 0) {
                    short newQ = (short) Math.min(quantity, slotMax);
                    if (newQ != 0) {
                        quantity -= newQ;
                        Item nItem = new Item(itemId, (short) 0, newQ, petid);
                        nItem.setFlag(flag);
                        nItem.setExpiration(expiration);
                        short newSlot = inv.addItem(nItem);
                        if (newSlot == -1) {
                            c.sendPacket(PacketCreator.getInventoryFull());
                            c.sendPacket(PacketCreator.getShowInventoryFull());
                            return false;
                        }
                        if (owner != null) {
                            nItem.setOwner(owner);
                        }
                        c.sendPacket(PacketCreator.modifyInventory(true, Collections.singletonList(new ModifyInventory(0, nItem))));
                        if (sandboxItem) {
                            chr.setHasSandboxItem();
                        }
                    } else {
                        c.sendPacket(PacketCreator.enableActions());
                        return false;
                    }
                }
            } else {
                Item nItem = new Item(itemId, (short) 0, quantity, petid);
                if (petid > 0 && nItem.getPetId() != petid) return false;
                nItem.setFlag(flag);
                nItem.setExpiration(expiration);
                short newSlot = inv.addItem(nItem);
                if (newSlot == -1) {
                    c.sendPacket(PacketCreator.getInventoryFull());
                    c.sendPacket(PacketCreator.getShowInventoryFull());
                    return false;
                }
                c.sendPacket(PacketCreator.modifyInventory(true, Collections.singletonList(new ModifyInventory(0, nItem))));
                if (InventoryManipulator.isSandboxItem(nItem)) {
                    chr.setHasSandboxItem();
                }
            }
        } else if (quantity == 1) {
            Item nEquip = ii.getEquipById(itemId);
            nEquip.setFlag(flag);
            nEquip.setExpiration(expiration);
            if (owner != null) {
                nEquip.setOwner(owner);
            }
            short newSlot = inv.addItem(nEquip);
            if (newSlot == -1) {
                c.sendPacket(PacketCreator.getInventoryFull());
                c.sendPacket(PacketCreator.getShowInventoryFull());
                return false;
            }
            c.sendPacket(PacketCreator.modifyInventory(true, Collections.singletonList(new ModifyInventory(0, nEquip))));
            if (InventoryManipulator.isSandboxItem(nEquip)) {
                chr.setHasSandboxItem();
            }
        } else {
            throw new RuntimeException("Trying to create equip with non-one quantity");
        }
        return true;
    }

    public static boolean addFromDrop(Client c, Item item) {
        return addFromDrop(c, item, true);
    }

    public static boolean addFromDrop(Client c, Item item, boolean show) {
        return addFromDrop(c, item, show, item.getPetId());
    }

    public static boolean addFromDrop(Client c, Item item, boolean show, int petId) {
        Character chr = c.getPlayer();
        InventoryType type = item.getInventoryType();

        Inventory inv = chr.getInventory(type);
        inv.lockInventory();
        try {
            return addFromDropInternal(c, chr, type, inv, item, show, petId);
        } finally {
            inv.unlockInventory();
        }
    }

    /**
     * 2026-12-05 扩展背包 WITHDRAW 指定槽落位：item 直接落到 targetInvSlot，
     * 不被同类合并截胡、不顺延到 firstFree。
     *
     * 底层逻辑：复制 addFromDropInternal 的权威流程（拾取限制/满包发包/沙盒标记），
     * 唯一差异是——不做同类合并（避免 item.position 被改写成已有栈槽位），
     * item 整体用 inv.addItemAt 精确落位而非 inv.addItem(firstFree)。
     * targetInvSlot<=0 走原 addFromDrop(c,item)，零回归。
     */
    public static boolean addFromDrop(Client c, Item item, short targetInvSlot) {
        if (targetInvSlot <= 0) {
            return addFromDrop(c, item);
        }
        Character chr = c.getPlayer();
        InventoryType type = item.getInventoryType();
        Inventory inv = chr.getInventory(type);
        inv.lockInventory();
        try {
            // 目标槽越界或已占用 → 退回原 addFromDrop（不破坏已有道具，保持旧语义）。
            if (targetInvSlot > inv.getSlotLimit() || inv.getItem(targetInvSlot) != null) {
                return addFromDropInternal(c, chr, type, inv, item, true, item.getPetId());
            }
            ItemInformationProvider ii = ItemInformationProvider.getInstance();
            int itemid = item.getItemId();
            if (ii.isPickupRestricted(itemid) && chr.haveItemWithId(itemid, true)) {
                c.sendPacket(PacketCreator.getInventoryFull());
                c.sendPacket(PacketCreator.showItemUnavailable());
                return false;
            }
            short quantity = item.getQuantity();
            if (!type.equals(InventoryType.EQUIP)) {
                short slotMax = ii.getSlotMax(c, itemid);
                if (slotMax <= 0 && item.getPetId() == -1 && !ItemConstants.isRechargeable(itemid)) return false;
                // 单槽装不下（quantity>slotMax）→ 退回原 addFromDrop 多槽分流，避免
                // addItemAt 同一 slot 反复 put 覆盖丢件（指定槽语义无法承载溢出）。
                if (quantity > slotMax) {
                    return addFromDropInternal(c, chr, type, inv, item, true, item.getPetId());
                }
                // ① 指定空槽不叠加：不做任何同类合并。审计 FOUR-ISSUES §① 坐实
                // addFromDropInternal:220 item.setPosition(eItem.getPosition()) 会把落位改写
                // 到已有栈——指定槽路径必须整体落目标槽，否则用户点名的空槽拿不到道具。
                Item nItem = new Item(itemid, (short) 0, quantity, item.getPetId());
                nItem.setExpiration(item.getExpiration());
                nItem.setOwner(item.getOwner());
                nItem.setFlag(item.getFlag());
                inv.addItemAt(targetInvSlot, nItem);
                item.setPosition(targetInvSlot);
                c.sendPacket(PacketCreator.modifyInventory(true,
                        Collections.singletonList(new ModifyInventory(0, nItem))));
                if (InventoryManipulator.isSandboxItem(nItem)) {
                    chr.setHasSandboxItem();
                }
            } else if (quantity == 1) {
                item.setPosition(targetInvSlot);
                inv.addItemAt(targetInvSlot, item);
                c.sendPacket(PacketCreator.modifyInventory(true,
                        Collections.singletonList(new ModifyInventory(0, item))));
                if (InventoryManipulator.isSandboxItem(item)) {
                    chr.setHasSandboxItem();
                }
            } else {
                log.warn("Tried to add Equip id {} with more than 1 quantity to slot {}", itemid, targetInvSlot);
                c.sendPacket(PacketCreator.getInventoryFull());
                c.sendPacket(PacketCreator.showItemUnavailable());
                return false;
            }
            c.sendPacket(PacketCreator.getShowItemGain(itemid, item.getQuantity()));
            return true;
        } finally {
            inv.unlockInventory();
        }
    }

    private static boolean addFromDropInternal(Client c, Character chr, InventoryType type, Inventory inv, Item item, boolean show, int petId) {
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        int itemid = item.getItemId();
        if (ii.isPickupRestricted(itemid) && chr.haveItemWithId(itemid, true)) {
            c.sendPacket(PacketCreator.getInventoryFull());
            c.sendPacket(PacketCreator.showItemUnavailable());
            return false;
        }
        short quantity = item.getQuantity();

        if (!type.equals(InventoryType.EQUIP)) {
            short slotMax = ii.getSlotMax(c, itemid);
            List<Item> existing = inv.listById(itemid);
            if (!ItemConstants.isRechargeable(itemid) && petId == -1) {
                if (slotMax <= 0) return false;
                if (existing.size() > 0) { // first update all existing slots to slotMax
                    Iterator<Item> i = existing.iterator();
                    while (quantity > 0) {
                        if (i.hasNext()) {
                            Item eItem = i.next();
                            short oldQ = eItem.getQuantity();
                            if (oldQ < slotMax && item.getFlag() == eItem.getFlag() && item.getOwner().equals(eItem.getOwner())) {
                                short newQ = (short) Math.min(oldQ + quantity, slotMax);
                                quantity -= (newQ - oldQ);
                                eItem.setQuantity(newQ);
                                item.setPosition(eItem.getPosition());
                                c.sendPacket(PacketCreator.modifyInventory(true, Collections.singletonList(new ModifyInventory(1, eItem))));
                            }
                        } else {
                            break;
                        }
                    }
                }
                while (quantity > 0) {
                    short newQ = (short) Math.min(quantity, slotMax);
                    quantity -= newQ;
                    Item nItem = new Item(itemid, (short) 0, newQ, petId);
                    nItem.setExpiration(item.getExpiration());
                    nItem.setOwner(item.getOwner());
                    nItem.setFlag(item.getFlag());
                    short newSlot = inv.addItem(nItem);
                    if (newSlot == -1) {
                        c.sendPacket(PacketCreator.getInventoryFull());
                        c.sendPacket(PacketCreator.getShowInventoryFull());
                        item.setQuantity((short) (quantity + newQ));
                        return false;
                    }
                    nItem.setPosition(newSlot);
                    item.setPosition(newSlot);
                    c.sendPacket(PacketCreator.modifyInventory(true, Collections.singletonList(new ModifyInventory(0, nItem))));
                    if (InventoryManipulator.isSandboxItem(nItem)) {
                        chr.setHasSandboxItem();
                    }
                }
            } else {
                Item nItem = new Item(itemid, (short) 0, quantity, petId);
                nItem.setExpiration(item.getExpiration());
                nItem.setFlag(item.getFlag());

                short newSlot = inv.addItem(nItem);
                if (newSlot == -1) {
                    c.sendPacket(PacketCreator.getInventoryFull());
                    c.sendPacket(PacketCreator.getShowInventoryFull());
                    return false;
                }
                nItem.setPosition(newSlot);
                item.setPosition(newSlot);
                c.sendPacket(PacketCreator.modifyInventory(true, Collections.singletonList(new ModifyInventory(0, nItem))));
                if (InventoryManipulator.isSandboxItem(nItem)) {
                    chr.setHasSandboxItem();
                }
                c.sendPacket(PacketCreator.enableActions());
            }
        } else if (quantity == 1) {
            short newSlot = inv.addItem(item);
            if (newSlot == -1) {
                c.sendPacket(PacketCreator.getInventoryFull());
                c.sendPacket(PacketCreator.getShowInventoryFull());
                return false;
            }
            item.setPosition(newSlot);
            c.sendPacket(PacketCreator.modifyInventory(true, Collections.singletonList(new ModifyInventory(0, item))));
            if (InventoryManipulator.isSandboxItem(item)) {
                chr.setHasSandboxItem();
            }
        } else {
            log.warn("Tried to pickup Equip id {} containing more than 1 quantity --> {}", itemid, quantity);
            c.sendPacket(PacketCreator.getInventoryFull());
            c.sendPacket(PacketCreator.showItemUnavailable());
            return false;
        }
        if (show) {
            c.sendPacket(PacketCreator.getShowItemGain(itemid, item.getQuantity()));
        }
        return true;
    }

    private static boolean haveItemWithId(Inventory inv, int itemid) {
        return inv.findById(itemid) != null;
    }

    public static boolean checkSpace(Client c, int itemid, int quantity, String owner) {
        return checkSpace(c, itemid, quantity, owner, false);
    }

    private static boolean checkSpace(Client c, int itemid, int quantity, String owner, boolean defaultGrant) {
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        InventoryType type = ItemConstants.getInventoryType(itemid);
        Character chr = c.getPlayer();
        Inventory inv = chr.getInventory(type);

        if (ii.isPickupRestricted(itemid)) {
            if (haveItemWithId(inv, itemid)) {
                return false;
            } else if (ItemConstants.isEquipment(itemid) && haveItemWithId(chr.getInventory(InventoryType.EQUIPPED), itemid)) {
                return false;
            }
        }

        if (!type.equals(InventoryType.EQUIP)) {
            short slotMax = ii.getSlotMax(c, itemid);
            List<Item> existing = inv.listById(itemid);

            final int numSlotsNeeded;
            if (ItemConstants.isRechargeable(itemid)) {
                numSlotsNeeded = 1;
            } else {
                if (slotMax <= 0 && !ItemConstants.isPet(itemid)) return false;
                if (existing.size() > 0) // first update all existing slots to slotMax
                {
                    for (Item eItem : existing) {
                        short oldQ = eItem.getQuantity();
                        if (oldQ < slotMax && (defaultGrant ? acceptsDefaultGrant(eItem) : owner.equals(eItem.getOwner()))) {
                            short newQ = (short) Math.min(oldQ + quantity, slotMax);
                            quantity -= (newQ - oldQ);
                        }
                        if (quantity <= 0) {
                            break;
                        }
                    }
                }

                if (slotMax > 0) {
                    numSlotsNeeded = (int) (Math.ceil(((double) quantity) / slotMax));
                } else {
                    numSlotsNeeded = 1;
                }
            }

            return !inv.isFull(numSlotsNeeded - 1);
        } else {
            return !inv.isFull();
        }
    }

    public static int checkSpaceProgressively(Client c, int itemid, int quantity, String owner, int usedSlots, boolean useProofInv) {
        // return value --> bit0: if has space for this one;
        //                  value after: new slots filled;
        // assumption: equipments always have slotMax == 1.

        int returnValue;

        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        InventoryType type = !useProofInv ? ItemConstants.getInventoryType(itemid) : InventoryType.CANHOLD;
        Character chr = c.getPlayer();
        Inventory inv = chr.getInventory(type);

        if (ii.isPickupRestricted(itemid)) {
            if (haveItemWithId(inv, itemid)) {
                return 0;
            } else if (ItemConstants.isEquipment(itemid) && haveItemWithId(chr.getInventory(InventoryType.EQUIPPED), itemid)) {
                return 0;   // thanks Captain & Aika & Vcoc for pointing out inventory checkup on player trades missing out one-of-a-kind items.
            }
        }

        if (!type.equals(InventoryType.EQUIP)) {
            short slotMax = ii.getSlotMax(c, itemid);
            final int numSlotsNeeded;

            if (ItemConstants.isRechargeable(itemid)) {
                numSlotsNeeded = 1;
            } else {
                if (slotMax <= 0 && !ItemConstants.isPet(itemid) && !ItemConstants.isEquipment(itemid)) return 0;
                List<Item> existing = inv.listById(itemid);

                if (existing.size() > 0) // first update all existing slots to slotMax
                {
                    for (Item eItem : existing) {
                        short oldQ = eItem.getQuantity();
                        if (oldQ < slotMax && owner.equals(eItem.getOwner())) {
                            short newQ = (short) Math.min(oldQ + quantity, slotMax);
                            quantity -= (newQ - oldQ);
                        }
                        if (quantity <= 0) {
                            break;
                        }
                    }
                }

                if (slotMax > 0) {
                    numSlotsNeeded = (int) (Math.ceil(((double) quantity) / slotMax));
                } else {
                    numSlotsNeeded = 1;
                }
            }

            returnValue = ((numSlotsNeeded + usedSlots) << 1);
            returnValue += (numSlotsNeeded == 0 || !inv.isFullAfterSomeItems(numSlotsNeeded - 1, usedSlots)) ? 1 : 0;
            //System.out.print(" needed " + numSlotsNeeded + " used " + usedSlots + " rval " + returnValue);
        } else {
            returnValue = ((quantity + usedSlots) << 1);
            returnValue += (!inv.isFullAfterSomeItems(0, usedSlots)) ? 1 : 0;
            //System.out.print(" eqpneeded " + 1 + " used " + usedSlots + " rval " + returnValue);
        }

        return returnValue;
    }

    public static void removeFromSlot(Client c, InventoryType type, short slot, short quantity, boolean fromDrop) {
        removeFromSlot(c, type, slot, quantity, fromDrop, false);
    }

    public static void removeFromSlot(Client c, InventoryType type, short slot, short quantity, boolean fromDrop, boolean consume) {
        Character chr = c.getPlayer();
        Inventory inv = chr.getInventory(type);
        Item item = inv.getItem(slot);
        boolean allowZero = consume && ItemConstants.isRechargeable(item.getItemId());

        if (type == InventoryType.EQUIPPED) {
            inv.lockInventory();
            try {
                chr.unequippedItem((Equip) item);
                inv.removeItem(slot, quantity, allowZero);
            } finally {
                inv.unlockInventory();
            }

            announceModifyInventory(c, item, fromDrop, allowZero);
            syncPetGear(chr, slot);
            if (chr.getMap() != null) {
                if (ItemConstants.isAndroid(item.getItemId()) || ItemConstants.isHeart(item.getItemId())) {
                    chr.refreshAndroidHeartState();
                }
                chr.refreshWornStats();
            }
        } else {
            int petid = item.getPetId();
            if (petid > -1) { // thanks Vcoc for finding a d/c issue with equipped pets and pets remaining on DB here
                int petIdx = chr.getPetIndex(petid);
                if (petIdx > -1) {
                    Pet pet = chr.getPet(petIdx);
                    chr.unEquipPet(pet, true);
                }

                inv.removeItem(slot, quantity, allowZero);
                if (type != InventoryType.CANHOLD) {
                    announceModifyInventory(c, item, fromDrop, allowZero);
                }

                // thanks Robin Schulz for noticing pet issues when moving pets out of inventory
            } else {
                inv.removeItem(slot, quantity, allowZero);
                if (type != InventoryType.CANHOLD) {
                    announceModifyInventory(c, item, fromDrop, allowZero);
                }
            }
        }
    }

    private static void announceModifyInventory(Client c, Item item, boolean fromDrop, boolean allowZero) {
        if (item.getQuantity() == 0 && !allowZero) {
            c.sendPacket(PacketCreator.modifyInventory(fromDrop, Collections.singletonList(new ModifyInventory(3, item))));
        } else {
            c.sendPacket(PacketCreator.modifyInventory(fromDrop, Collections.singletonList(new ModifyInventory(1, item))));
        }
    }

    public static void removeById(Client c, InventoryType type, int itemId, int quantity, boolean fromDrop, boolean consume) {
        int removeQuantity = quantity;
        Inventory inv = c.getPlayer().getInventory(type);
        int slotLimit = type == InventoryType.EQUIPPED ? 128 : inv.getSlotLimit();

        for (short i = 0; i <= slotLimit; i++) {
            Item item = inv.getItem((short) (type == InventoryType.EQUIPPED ? -i : i));
            if (item != null) {
                if (item.getItemId() == itemId || item.getCashId() == itemId) {
                    if (removeQuantity <= item.getQuantity()) {
                        removeFromSlot(c, type, item.getPosition(), (short) removeQuantity, fromDrop, consume);
                        removeQuantity = 0;
                        break;
                    } else {
                        removeQuantity -= item.getQuantity();
                        removeFromSlot(c, type, item.getPosition(), item.getQuantity(), fromDrop, consume);
                    }
                }
            }
        }
        if (removeQuantity > 0 && type != InventoryType.CANHOLD) {
            throw new RuntimeException("[Hack] Not enough items available of Item:" + itemId + ", Quantity (After Quantity/Over Current Quantity): " + (quantity - removeQuantity) + "/" + quantity);
        }
    }

    private static boolean isSameOwner(Item source, Item target) {
        return source.getOwner().equals(target.getOwner());
    }

    public static void move(Client c, InventoryType type, short src, short dst) {
        Inventory inv = c.getPlayer().getInventory(type);

        if (src < 0 || dst < 0) {
            return;
        }
        if (dst > inv.getSlotLimit()) {
            return;
        }
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        Item source = inv.getItem(src);
        Item initialTarget = inv.getItem(dst);
        if (source == null) {
            return;
        }
        short olddstQ = -1;
        if (initialTarget != null) {
            olddstQ = initialTarget.getQuantity();
        }
        short oldsrcQ = source.getQuantity();
        short slotMax = ii.getSlotMax(c, source.getItemId());
        inv.move(src, dst, slotMax);
        final List<ModifyInventory> mods = new ArrayList<>();
        if (!(type.equals(InventoryType.EQUIP) || type.equals(InventoryType.CASH)) && initialTarget != null && initialTarget.getItemId() == source.getItemId() && !ItemConstants.isRechargeable(source.getItemId()) && isSameOwner(source, initialTarget)) {
            if ((olddstQ + oldsrcQ) > slotMax) {
                mods.add(new ModifyInventory(1, source));
                mods.add(new ModifyInventory(1, initialTarget));
            } else {
                mods.add(new ModifyInventory(3, source));
                mods.add(new ModifyInventory(1, initialTarget));
            }
        } else {
            mods.add(new ModifyInventory(2, source, src));
        }
        c.sendPacket(PacketCreator.modifyInventory(true, mods));
        // 添加物品代码提示
        if (GameConfig.getServerBoolean("use_debug") && c.getPlayer().isGM()) { // 假设isGM()是检查玩家是否是管理员的方法
            int itemID = source.getItemId();
            c.getPlayer().dropMessage(5, I18nUtil.getMessage("InventoryManipulator.handlePacket.message1")  + itemID);
        }
    }

    /*
    穿上装备判断
     */
    public static void equip(Client c, short src, short dst) {
        ItemInformationProvider ii = ItemInformationProvider.getInstance();

        Character chr = c.getPlayer();
        Inventory eqpInv = chr.getInventory(InventoryType.EQUIP);
        Inventory eqpdInv = chr.getInventory(InventoryType.EQUIPPED);

        Equip source = (Equip) eqpInv.getItem(src);
        int itemGender = ItemId.getGender(source.getItemId());
        //控制台参数为true时进行校验判断
        if(GameConfig.getServerBoolean("use_equipment_gender_limit") && itemGender != 2 && itemGender != chr.getGender()) {  //判断装备是否要求角色性别
            c.sendPacket(PacketCreator.enableActions());
            chr.dropMessage(1,I18nUtil.getMessage("InventoryManipulator.equip.message1"));    //发送弹窗提示性别不符
            log.warn(I18nUtil.getLogMessage("InventoryManipulator.warn.equip.message1"),      //后台记录信息
                    chr.getName(),
                    chr.getGender() <= 0 ? I18nUtil.getMessage("Character.Gender0") : I18nUtil.getMessage("Character.Gender1"),
                    ii.getName(source.getItemId()),
                    itemGender <= 0 ? I18nUtil.getMessage("Character.Gender0") : I18nUtil.getMessage("Character.Gender1"),
                    source.getItemId()
            );
            return;
        }
        if (source == null || !ii.canWearEquipment(chr, source, dst)) {
            c.sendPacket(PacketCreator.enableActions());
            return;
        } else if ((ItemId.isExplorerMount(source.getItemId()) && chr.isCygnus()) ||
                ((ItemId.isCygnusMount(source.getItemId())) && !chr.isCygnus())) {// Adventurer taming equipment    //冒险家驯服设备
            return;
        }
        boolean itemChanged = false;

        if (ii.isUntradeableOnEquip(source.getItemId())) {
            short flag = source.getFlag();      // thanks BHB for noticing flags missing after equipping these      //感谢BHB在安装这些设备后发现旗帜丢失
            flag |= ItemConstants.UNTRADEABLE;
            source.setFlag(flag);

            itemChanged = true;
        }
        // ===== 2026-11-25 P0：穿戴机器人/心脏副作用（197 MapleInventoryManipulator:1174-1207 逻辑参考） =====
        // 197 对心脏直接置「不可交易」并 checkAndroidFlag()；s9 的 Equip.flag 有 UNTRADEABLE(0x08) 位，
        // 但没有 ANDROID_ACTIVATED bit（ItemConstants 仅 LOCK/SPIKES/.../MERGE_UNTRADEABLE），
        // 故此处只落地「不可交易」flag；ANDROID_ACTIVATED 位标注预留。
        if (ItemConstants.isHeart(source.getItemId())) {
            short flag = source.getFlag();
            if ((flag & ItemConstants.UNTRADEABLE) == 0) {
                flag |= ItemConstants.UNTRADEABLE;
                source.setFlag(flag);
                itemChanged = true;
            }
            // 预留：197 的 ANDROID_ACTIVATED flag bit s9 无定义，不动 wire/flag 枚举。
            log.info("[AndroidHeart]穿戴心脏: 角色={}, itemId={}, slot={}, 已置不可交易flag(0x08); ANDROID_ACTIVATED位预留(s9无bit)",
                    chr.getName(), source.getItemId(), dst);
        }
        // 197 对机器人首次穿戴会 setUniqueId + MapleAndroid.create + flag|=不可交易；
        // s9 无 uniqueId 字段、无 MapleAndroid 实体类，不凭空造——落地「不可交易」flag + 状态记录。
        if (ItemConstants.isAndroid(source.getItemId())) {
            short flag = source.getFlag();
            if ((flag & ItemConstants.UNTRADEABLE) == 0) {
                flag |= ItemConstants.UNTRADEABLE;
                source.setFlag(flag);
                itemChanged = true;
            }
            log.info("[AndroidHeart]穿戴机器人: 角色={}, itemId={}, slot={}, 已置不可交易flag(0x08); "
                            + "197 MapleAndroid.create/setUniqueId/MapleAndroid 实体广播预留（s9无底座），完整机器人外观实体未实现，仅装备状态同步",
                    chr.getName(), source.getItemId(), dst);
        }
        // 197 equip :1208-1215：机器人槽变化（已有 android 时）按 dst 段重置/更新外观。
        // s9 wire 保持自洽（EquipSlot.ANDROID = -1200..-1206 / -1300..-1306 / -60/-160），
        // 但无 AndroidPacket，故仅日志预留，不广播。
        if (chr.getEquippedAndroidItemId() != 0) {
            if (dst <= -1300) {
                log.info("[AndroidHeart]机器人槽重置预留: 角色={}, slot={} (197 setAndroid(现android) 重置)",
                        chr.getName(), dst);
            } else if (dst <= -1200) {
                log.info("[AndroidHeart]机器人槽外观更新预留: 角色={}, slot={}, itemId={} "
                                + "(197 updateAndroid(dst,itemId); s9无AndroidPacket)",
                        chr.getName(), dst, source.getItemId());
            }
        }
        switch (dst) {
        case -6: // unequip the overall
            Item top = eqpdInv.getItem((short) -5);
            if (top != null && ItemConstants.isOverall(top.getItemId())) {
                if (eqpInv.isFull()) {
                    c.sendPacket(PacketCreator.getInventoryFull());
                    c.sendPacket(PacketCreator.getShowInventoryFull());
                    return;
                }
                unequip(c, (byte) -5, eqpInv.getNextFreeSlot());
            }
            break;
        case -5:
            final Item bottom = eqpdInv.getItem((short) -6);
            if (bottom != null && ItemConstants.isOverall(source.getItemId())) {
                if (eqpInv.isFull()) {
                    c.sendPacket(PacketCreator.getInventoryFull());
                    c.sendPacket(PacketCreator.getShowInventoryFull());
                    return;
                }
                unequip(c, (byte) -6, eqpInv.getNextFreeSlot());
            }
            break;
        case -10: // check if weapon is two-handed
            Item weapon = eqpdInv.getItem((short) -11);
            if (weapon != null && ii.isTwoHanded(weapon.getItemId())
                    && !EquipSlot.supportsOffHand(weapon.getItemId(), source.getItemId())) {
                if (eqpInv.isFull()) {
                    c.sendPacket(PacketCreator.getInventoryFull());
                    c.sendPacket(PacketCreator.getShowInventoryFull());
                    return;
                }
                unequip(c, (byte) -11, eqpInv.getNextFreeSlot());
            }
            break;
        case -11:
            Item shield = eqpdInv.getItem((short) -10);
            if (shield != null && ii.isTwoHanded(source.getItemId())
                    && !EquipSlot.supportsOffHand(source.getItemId(), shield.getItemId())) {
                if (eqpInv.isFull()) {
                    c.sendPacket(PacketCreator.getInventoryFull());
                    c.sendPacket(PacketCreator.getShowInventoryFull());
                    return;
                }
                unequip(c, (byte) -10, eqpInv.getNextFreeSlot());
            }
            break;
        case -18:
            if (chr.getMapleMount() != null) {
                chr.getMapleMount().setItemId(source.getItemId());
            }
            break;
        }

        //1112413, 1112414, 1112405 (Lilin's Ring)
        source = (Equip) eqpInv.getItem(src);
        // 先完成绑定与回包快照，避免准备失败时原格和目标格已经移除。
        final List<ModifyInventory> mods = new ArrayList<>();
        if (itemChanged) {
            mods.add(new ModifyInventory(3, source));
            mods.add(new ModifyInventory(0, source.copy()));//to prevent crashes
        }

        eqpInv.removeSlot(src);

        Equip target;
        eqpdInv.lockInventory();
        try {
            target = (Equip) eqpdInv.getItem(dst);
            if (target != null) {
                chr.unequippedItem(target);
                eqpdInv.removeSlot(dst);
            }
        } finally {
            eqpdInv.unlockInventory();
        }

        source.setPosition(dst);

        eqpdInv.lockInventory();
        try {
            if (source.getRingId() > -1) {
                chr.getRingById(source.getRingId()).equip();
            }
            chr.equippedItem(source);
            eqpdInv.addItemFromDB(source);
        } finally {
            eqpdInv.unlockInventory();
        }

        if (target != null) {
            target.setPosition(src);
            eqpInv.addItemFromDB(target);
        }
        if (chr.getBuffedValue(BuffStat.BOOSTER) != null && ItemConstants.isWeapon(source.getItemId())) {
            chr.cancelBuffStats(BuffStat.BOOSTER);
        }

        mods.add(new ModifyInventory(2, source, src));
        c.sendPacket(PacketCreator.modifyInventory(true, mods));
        syncPetGear(chr, dst);
        chr.equipChanged();
        // 换装后统一同步机器人/心脏装备状态（197 此处为 setAndroid/checkHearts 广播；s9 仅状态+日志）
        chr.refreshAndroidHeartState();
        org.gms.reincarnation.ReincarnationSupport.onEquipped(chr, source.getItemId());
    }

    // 先回执背包，再把最终状态一次性广播给主人和已看到该宠物的玩家。
    private static void syncPetGear(Character chr, short slot) {
        for (byte i = 0; i < ItemConstants.PET_EQUIP_SLOTS.size(); i++) {
            var slots = ItemConstants.PET_EQUIP_SLOTS.get(i);
            if (slot != slots.nameTag() && slot != slots.equip() && slot != slots.chatBalloon()) continue;
            Pet pet = chr.getPet(i);
            MapleMap map = chr.getMap();
            if (map == null || pet == null || !pet.isSummoned()) return;
            Packet gear = PacketCreator.petGear(chr, pet, i);
            if (slot == slots.nameTag()) {
                map.broadcastPetUpdate(chr, List.of(PacketCreator.changePetName(chr, pet.getName(), i), gear));
            } else {
                map.broadcastPetUpdate(chr, List.of(gear));
            }
            return;
        }
    }

    /** 卸装和穿戴中直接丢弃都不能遗留孤立的副刀、火药桶或遗物。副手自身始终允许取下。 */
    private static boolean mustRemoveOffHandFirst(Client c, Inventory equipped, short src) {
        if (src != -11) {
            return false;
        }
        Item offHand = equipped.getItem((short) -10);
        if (offHand == null || (!EquipSlot.hasPairedBlade(src, offHand.getItemId())
                && !ItemConstants.isPowderKeg(offHand.getItemId())
                && !ItemConstants.isMagicArrow(offHand.getItemId())
                && !ItemConstants.isPathfinderRelic(offHand.getItemId()))) {
            return false;
        }
        c.sendPacket(PacketCreator.showItemUnavailable());
        c.sendPacket(PacketCreator.enableActions());
        return true;
    }

    public static void unequip(Client c, short src, short dst) {
        Character chr = c.getPlayer();
        Inventory eqpInv = chr.getInventory(InventoryType.EQUIP);
        Inventory eqpdInv = chr.getInventory(InventoryType.EQUIPPED);

        // addItemFromDB 不核背包容量，拒绝越界目的地，避免满包卸装写入不可见位置。
        if (src >= 0 || dst <= 0 || dst > eqpInv.getSlotLimit()) {
            c.sendPacket(PacketCreator.enableActions());
            return;
        }
        if (mustRemoveOffHandFirst(c, eqpdInv, src)) {
            return;
        }
        Equip source = (Equip) eqpdInv.getItem(src);
        Equip target = (Equip) eqpInv.getItem(dst);
        if (source == null) {
            c.sendPacket(PacketCreator.enableActions());
            return;
        }
        // 2026-11-26 一次性全修：客户端背包视图与服务端库存不一致时，
        // 客户端 find_free_slot 报的 dest 在服务端可能已被占用（实测角色1：
        // 客户端认为 101/102 空，服务端 1..104 全满）。旧守卫
        // `target != null && src <= 0`（src 卸下恒为负）会无条件命中 →
        // getInventoryFull + return，导致所有双击/拖拽卸下静默失败。
        // 对齐 197 原意（防止把物品塞进已被占用的装备槽），但改为：
        // 目标位被占时，服务端自选一个真正的空位落装；确实满背包才拒绝。
        // 落位通过下方 ModifyInventory(2, source, src) 回传真实 position，
        // 客户端会同步，不依赖它原先报的 dst。
        if (target != null && src <= 0) {
            short freeSlot = eqpInv.getNextFreeSlot();
            if (freeSlot < 0) {
                c.sendPacket(PacketCreator.getInventoryFull());
                return;
            }
            dst = freeSlot;
            target = null;
            log.info("[UnequipFix] 客户端报的dest被占，服务端改落空位: chr={}, src={}, itemId={}, newDst={}",
                     chr.getName(), src, source.getItemId(), dst);
        }

        eqpdInv.lockInventory();
        try {
            if (source.getRingId() > -1) {
                chr.getRingById(source.getRingId()).unequip();
            }
            chr.unequippedItem(source);
            eqpdInv.removeSlot(src);
        } finally {
            eqpdInv.unlockInventory();
        }

        if (target != null) {
            eqpInv.removeSlot(dst);
        }
        // 2026-12-04：从扩展背包取出并穿戴的装备，卸下时自动归还原槽。
        // 命中来源映射时不落角色背包 EQUIP，直接归还扩展背包；清空客户端 EQUIP 视图。
        boolean returnedToBag = false;
        if (StorageBag.returnToBagOnUnequip(source, chr.getId())) {
            c.sendPacket(PacketCreator.modifyInventory(false, Collections.singletonList(new ModifyInventory(1, source))));
            returnedToBag = true;
            if (target != null) {
                target.setPosition(src);
                eqpdInv.addItemFromDB(target);
            }
        }
        if (!returnedToBag) {
            source.setPosition(dst);
            eqpInv.addItemFromDB(source);
            if (target != null) {
                target.setPosition(src);
                eqpdInv.addItemFromDB(target);
            }
        }

        // ===== 2026-11-25 P0：卸下机器人/心脏副作用（197 MapleInventoryManipulator:1423-1429 逻辑参考） =====
        // 197 此处 removeAndroid() + AndroidPacket.removeAndroidHeart() 广播；s9 无实体/包，
        // 仅记录 INFO 日志并由 refreshAndroidHeartState 清除状态，标注「完整实体未实现」。
        if (ItemConstants.isAndroid(source.getItemId())) {
            log.info("[AndroidHeart]卸下机器人: 角色={}, itemId={}, slot={}; "
                            + "197 removeAndroid() 广播预留（s9 无 AndroidPacket）",
                    chr.getName(), source.getItemId(), src);
        }
        if (ItemConstants.isHeart(source.getItemId())) {
            log.info("[AndroidHeart]卸下心脏: 角色={}, itemId={}, slot={}; "
                            + "197 removeAndroidHeart()+removeAndroid() 广播预留（s9 无 AndroidPacket）",
                    chr.getName(), source.getItemId(), src);
        }
        // 197 unequip :1430-1436：其它机器人槽卸下时 setAndroid/updateAndroid(src,0)，s9 仅日志预留。
        if (chr.getEquippedAndroidItemId() != 0 && src <= -1200) {
            log.info("[AndroidHeart]机器人槽卸下更新预留: 角色={}, slot={} "
                            + "(197 src<=-1300 setAndroid / src<=-1200 updateAndroid(src,0); s9无AndroidPacket)",
                    chr.getName(), src);
        }
        c.sendPacket(PacketCreator.modifyInventory(true, Collections.singletonList(new ModifyInventory(2, source, src))));
        syncPetGear(chr, src);
        chr.equipChanged();
        // 换装后统一同步机器人/心脏装备状态（清除已卸下的 itemId；197 为 broadcast 移除，s9 仅状态+日志）
        chr.refreshAndroidHeartState();
        org.gms.reincarnation.ReincarnationSupport.onUnequipped(chr, source.getItemId());
    }

    private static boolean isDisappearingItemDrop(Item it) {
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        if (ii.isDropRestricted(it.getItemId())) {
            return true;
        } else if (ii.isCash(it.getItemId())) {
            // 现金房成交后的永久绑定不随普通现金物品的丢弃开关改变。拆分副本也保留这两个标记。
            if (CashTradeRules.bound(it)) return true;
            if (GameConfig.getServerBoolean("use_enforce_unmerchable_cash")) {     // thanks Ari for noticing cash drops not available server-side
                return true;
            } else {
                return ItemConstants.isPet(it.getItemId()) && GameConfig.getServerBoolean("use_enforce_unmerchable_pet");
            }
        } else if (isDroppedItemRestricted(it)) {
            return true;
        } else {
            return ItemId.isWeddingRing(it.getItemId());
        }
    }

    public static void drop(Client c, InventoryType type, short src, short quantity) {
        if (src < 0) {
            type = InventoryType.EQUIPPED;
        }

        Character chr = c.getPlayer();
        Inventory inv = chr.getInventory(type);
        if (mustRemoveOffHandFirst(c, inv, src)) {
            return;
        }
        Item source = inv.getItem(src);

        if (chr.isGM() && chr.gmLevel() < GameConfig.getServerInt("minimum_gm_level_to_drop")) {
            chr.message("You cannot drop items at your GM level.");
            log.info("GM %s tried to drop item id %d", chr.getName(), source.getItemId());
            return;
        }

        if (chr.getTrade() != null || chr.getMiniGame() != null || source == null) { //Only check needed would prob be merchants (to see if the player is in one)
            return;
        }
        int itemId = source.getItemId();

        MapleMap map = chr.getMap();
        if ((!ItemConstants.isRechargeable(itemId) && source.getQuantity() < quantity) || quantity < 0) {
            return;
        }

        int petid = source.getPetId();
        if (petid > -1) {
            int petIdx = chr.getPetIndex(petid);
            if (petIdx > -1) {
                Pet pet = chr.getPet(petIdx);
                chr.unEquipPet(pet, true);
            }
        }

        Point dropPos = new Point(chr.getPosition());
        if (quantity < source.getQuantity() && !ItemConstants.isRechargeable(itemId)) {
            Item target = source.copy();
            target.setQuantity(quantity);
            source.setQuantity((short) (source.getQuantity() - quantity));
            c.sendPacket(PacketCreator.modifyInventory(true, Collections.singletonList(new ModifyInventory(1, source))));

            if (ItemConstants.isNewYearCardEtc(itemId)) {
                if (itemId == ItemId.NEW_YEARS_CARD_SEND) {
                    NewYearCardRecord.removeAllNewYearCard(true, chr);
                    c.getAbstractPlayerInteraction().removeAll(ItemId.NEW_YEARS_CARD_SEND);
                } else {
                    NewYearCardRecord.removeAllNewYearCard(false, chr);
                    c.getAbstractPlayerInteraction().removeAll(ItemId.NEW_YEARS_CARD_RECEIVED);
                }
            }

            if (isDisappearingItemDrop(target)) {
                map.disappearingItemDrop(chr, chr, target, dropPos);
            } else {
                map.spawnItemDrop(chr, chr, target, dropPos, true, true);
            }
        } else {
            if (type == InventoryType.EQUIPPED) {
                inv.lockInventory();
                try {
                    chr.unequippedItem((Equip) source);
                    inv.removeSlot(src);
                } finally {
                    inv.unlockInventory();
                }
            } else {
                inv.removeSlot(src);
            }

            c.sendPacket(PacketCreator.modifyInventory(true, Collections.singletonList(new ModifyInventory(3, source))));
            if (src < 0) {
                syncPetGear(chr, src);
                chr.equipChanged();
                org.gms.reincarnation.ReincarnationSupport.onUnequipped(chr, itemId);
            } else if (ItemConstants.isNewYearCardEtc(itemId)) {
                if (itemId == ItemId.NEW_YEARS_CARD_SEND) {
                    NewYearCardRecord.removeAllNewYearCard(true, chr);
                    c.getAbstractPlayerInteraction().removeAll(ItemId.NEW_YEARS_CARD_SEND);
                } else {
                    NewYearCardRecord.removeAllNewYearCard(false, chr);
                    c.getAbstractPlayerInteraction().removeAll(ItemId.NEW_YEARS_CARD_RECEIVED);
                }
            }

            if (isDisappearingItemDrop(source)) {
                map.disappearingItemDrop(chr, chr, source, dropPos);
            } else {
                map.spawnItemDrop(chr, chr, source, dropPos, true, true);
            }
        }

        int quantityNow = chr.getItemQuantity(itemId, false);
        if (itemId == chr.getItemEffect()) {
            if (quantityNow <= 0) {
                chr.setItemEffect(0);
                map.broadcastMessage(PacketCreator.itemEffect(chr.getId(), 0));
            }
        } else if (itemId == ItemId.CHALKBOARD_1 || itemId == ItemId.CHALKBOARD_2) {
            if (source.getQuantity() <= 0) {
                chr.setChalkboard(null);
            }
        } else if (itemId == ItemId.ARPQ_SPIRIT_JEWEL) {
            chr.updateAriantScore(quantityNow);
        }
    }

    private static boolean isDroppedItemRestricted(Item it) {
        return GameConfig.getServerBoolean("use_erase_untradeable_drop") && it.isUntradeable();
    }

    public static boolean isSandboxItem(Item it) {
        return (it.getFlag() & ItemConstants.SANDBOX) == ItemConstants.SANDBOX;
    }
}
