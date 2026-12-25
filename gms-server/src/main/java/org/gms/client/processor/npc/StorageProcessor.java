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
package org.gms.client.processor.npc;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.autoban.AutobanFactory;
import org.gms.client.Stat;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.manipulator.DropCapacity;
import org.gms.client.inventory.manipulator.KarmaManipulator;
import org.gms.config.GameConfig;
import org.gms.constants.id.ItemId;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.packet.InPacket;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.server.ItemInformationProvider;
import org.gms.server.Storage;
import org.gms.util.PacketCreator;

import java.util.List;

/**
 * @author Matze
 * @author Ronan - inventory concurrency protection on storing items
 */
public class StorageProcessor {
    private static final Logger log = LoggerFactory.getLogger(StorageProcessor.class);

    public static void storageAction(InPacket p, Client c) {
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        Character chr = c.getPlayer();
        Storage storage = chr.getStorage();
        String gmBlockedStorageMessage = "当前GM级别禁止使用仓库";

        byte mode = p.readByte();

        if (chr.getLevel() < 15) {
            chr.dropMessage(1, "15级以后才可以使用仓库服务");
            c.sendPacket(PacketCreator.enableActions());
            return;
        }

        if (c.tryacquireClient()) {
            try {
                switch (mode) {
                case 4: { // Take out
                    byte type = p.readByte();
                    byte slot = p.readByte();
                    if (slot < 0 || slot > storage.getSlots()) { // removal starts at zero
                        AutobanFactory.PACKET_EDIT.alert(c.getPlayer(), c.getPlayer().getName() + " tried to packet edit with storage.");
                        log.warn("Chr {} tried to work with storage slot {}", c.getPlayer().getName(), slot);
                        c.disconnect(true, false);
                        return;
                    }

                    InventoryType category = InventoryType.getByType(type);
                    Item item = storage.selectedItem(category, slot);
                    if (item == null) {
                        c.sendPacket(PacketCreator.getStorageError((byte) 0x0A));
                        return;
                    }

                    if (hasGMRestrictions(chr)) {
                        chr.dropMessage(1, gmBlockedStorageMessage);
                        log.info(String.format("GM %s blocked from using storage", chr.getName()));
                        chr.sendPacket(PacketCreator.enableActions());
                        return;
                    }

                    if (ii.isPickupRestricted(item.getItemId()) && chr.haveItemWithId(item.getItemId(), true)) {
                        c.sendPacket(PacketCreator.getStorageError((byte) 0x0C));
                        return;
                    }
                    int fee = storage.getTakeOutFee();
                    if (fee < 0 || chr.getMeso() < fee) {
                        c.sendPacket(PacketCreator.getStorageError((byte) 0x0B));
                        return;
                    }
                    Item received = InventoryTransfer.copy(item);
                    if (received == null) {
                        c.sendPacket(PacketCreator.getStorageError((byte) 0x0A));
                        return;
                    }
                    KarmaManipulator.toggleKarmaFlagToUntradeable(received);
                    List<DropCapacity.Placement> plan = DropCapacity.plan(c, List.of(received));
                    if (plan == null) {
                        c.sendPacket(PacketCreator.getStorageError((byte) 0x0A));
                        return;
                    }
                    InventoryTransfer transfer = InventoryTransfer.receive(plan);
                    if (transfer == null || !chr.transferStorage(-fee, () -> storage.whileOpen(() ->
                            storage.selectedItem(category, slot) == item && transfer.apply(() -> storage.takeOut(item))))) {
                        c.sendPacket(PacketCreator.getStorageError((byte) 0x0A));
                        return;
                    }
                    transfer.notifyPlayer(chr);
                    if (fee != 0) chr.updateSingleStat(Stat.MESO, chr.getMeso());
                    storage.sendTakenOut(c, category);
                    break;
                }
                case 5: { // Store
                    short slot = p.readShort();
                    int itemId = p.readInt();
                    short quantity = p.readShort();
                    InventoryType invType = ItemConstants.getInventoryType(itemId);
                    if (invType.getType() < 1 || invType.getType() > 5) {
                        c.sendPacket(PacketCreator.enableActions());
                        return;
                    }
                    Inventory inv = chr.getInventory(invType);
                    if (slot < 1 || slot > inv.getSlotLimit()) { // player inv starts at one
                        AutobanFactory.PACKET_EDIT.alert(c.getPlayer(),
                                c.getPlayer().getName() + " tried to packet edit with storage.");
                        log.warn("Chr {} tried to store item at slot {}", c.getPlayer().getName(), slot);
                        c.disconnect(true, false);
                        return;
                    }

                    if (hasGMRestrictions(chr)) {
                        chr.dropMessage(1, gmBlockedStorageMessage);
                        log.info(String.format("GM %s blocked from using storage", chr.getName()));
                        chr.sendPacket(PacketCreator.enableActions());
                        return;
                    }

                    if (quantity < 1) {
                        c.sendPacket(PacketCreator.enableActions());
                        return;
                    }
                    if (storage.isFull()) {
                        c.sendPacket(PacketCreator.getStorageError((byte) 0x11));
                        return;
                    }
                    int fee = storage.getStoreFee();
                    if (fee < 0 || chr.getMeso() < fee) {
                        c.sendPacket(PacketCreator.getStorageError((byte) 0x0B));
                        return;
                    }
                    Item source = inv.getItem(slot);
                    if (source == null || source.getItemId() != itemId || ItemId.isWeddingRing(itemId)
                            || ItemId.isWeddingToken(itemId)) {
                        c.sendPacket(PacketCreator.enableActions());
                        return;
                    }
                    if (ItemConstants.isRechargeable(itemId)) quantity = source.getQuantity();
                    if (quantity < 1 || source.getQuantity() < quantity) {
                        c.sendPacket(PacketCreator.enableActions());
                        return;
                    }
                    // 宠物复制和解除召唤可能访问数据库，必须在资金、仓库及背包临界区外完成。
                    if (source.getPetId() != -1) {
                        byte index = chr.getPetIndex(source.getPetId());
                        if (index >= 0) chr.unEquipPet(chr.getPet(index), true);
                    }
                    Item stored = InventoryTransfer.copy(source);
                    if (stored == null) {
                        c.sendPacket(PacketCreator.enableActions());
                        return;
                    }
                    stored.setQuantity(quantity);
                    KarmaManipulator.toggleKarmaFlagToUntradeable(stored);
                    InventoryTransfer transfer = InventoryTransfer.remove(inv, source, quantity);
                    if (transfer == null || !chr.transferStorage(-fee, () -> storage.whileOpen(() ->
                            transfer.apply(() -> storage.store(stored))))) {
                        c.sendPacket(PacketCreator.getStorageError((byte) 0x11));
                        return;
                    }
                    transfer.notifyPlayer(chr);
                    if (fee != 0) chr.updateSingleStat(Stat.MESO, chr.getMeso());
                    storage.sendStored(c, invType);
                    break;
                }
                case 6: // Arrange items
                    if (GameConfig.getServerBoolean("use_storage_item_sort") && !storage.arrangeItems(c)) {
                        c.sendPacket(PacketCreator.getStorageError((byte) 0x0A));
                    }
                    c.sendPacket(PacketCreator.enableActions());
                    break;
                case 7: { // Mesos
                    long meso = p.readLong();

                    if (hasGMRestrictions(chr)) {
                        chr.dropMessage(1, gmBlockedStorageMessage);
                        log.info(String.format("GM %s blocked from using storage", chr.getName()));
                        chr.sendPacket(PacketCreator.enableActions());
                        return;
                    }

                    if (chr.transferStorage(meso, () -> storage.whileOpen(() -> storage.moveMeso(meso)))) {
                        chr.updateSingleStat(Stat.MESO, chr.getMeso());
                        storage.sendMeso(c);
                    } else {
                        c.sendPacket(PacketCreator.enableActions());
                        return;
                    }
                    break;
                }
                case 8: // Close (unless the player decides to enter cash shop)
                    storage.close();
                    break;
                }
            } finally {
                c.releaseClient();
            }
        }
    }

    private static boolean hasGMRestrictions(Character character) {
        return character.isGM() && character.gmLevel() < GameConfig.getServerInt("minimum_gm_level_to_use_storage");
    }
}
