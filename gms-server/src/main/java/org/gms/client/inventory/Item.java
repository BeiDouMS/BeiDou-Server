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
package org.gms.client.inventory;

import org.gms.client.inventory.manipulator.KarmaManipulator;
import org.gms.constants.inventory.ItemConstants;
import org.gms.dao.entity.ItemStoreRow;
import org.gms.service.ItemContainerVersion;
import org.gms.server.ItemInformationProvider;

import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

public class Item implements Comparable<Item> {

    private static final AtomicInteger runningCashId = new AtomicInteger(777000000);  // pets & rings shares cashid values

    private final int id;
    private int cashId;
    private int sn;
    private short position;
    private short quantity;
    private int petid = -1;
    private Pet pet = null;
    private String owner = "";
    protected List<String> itemLog;
    private short flag;
    private long expiration = -1;
    private String giftFrom = "";
    private long inventoryItemId = 0;

    public Item(int id, short position, short quantity) {
        this.id = id;
        this.position = position;
        this.quantity = quantity;
        this.itemLog = new LinkedList<>();
        this.flag = 0;
    }

    public Item(int id, short position, short quantity, int petid) {
        this.id = id;
        this.position = position;
        this.quantity = quantity;
        if (petid > -1) {   // issue with null "pet" having petid > -1 found thanks to MedicOP
            this.pet = Pet.loadFromDb(id, position, petid);
            if (this.pet == null) {
                petid = -1;
            }
        }
        this.petid = petid;
        this.flag = 0;
        this.itemLog = new LinkedList<>();
    }

    // 逻辑实例与 inventoryitems 行号无关。普通模板复制不拷贝身份，明确移交才延续原实例。
    private volatile EquipmentKey equipmentKey;
    private transient volatile ItemContainerVersion.Link equipmentContainer;

    final synchronized ItemContainerVersion.Link containerLink() {
        if (equipmentContainer == null) equipmentContainer = new ItemContainerVersion.Link(null);
        return equipmentContainer;
    }

    final void loadedIn(ItemContainerVersion version) {
        equipmentContainer = new ItemContainerVersion.Link(version);
    }

    private record EquipmentKey(long id, String claim, int store, int owner, EquipmentKey previous) {
        boolean descendsFrom(String key) {
            for (EquipmentKey prior = previous; prior != null; prior = prior.previous) {
                if (prior.claim.equals(key)) return true;
            }
            return false;
        }
    }

    private synchronized EquipmentKey equipmentKey() {
        if (equipmentKey == null) {
            // 迁移保留 [2^32, 2^33)；新实例使用正 long 的高区，数据库再做唯一性校验。
            long uid = ItemStoreRow.newInstanceId();
            equipmentKey = new EquipmentKey(uid, UUID.randomUUID().toString(), 0, 0, null);
        }
        return equipmentKey;
    }

    public final long getEquipmentInstanceId() {
        return this instanceof Equip ? equipmentKey().id : 0;
    }

    public final Item copyForTransfer() {
        Item next = copy();
        if (this instanceof Equip && next instanceof Equip) {
            next.equipmentKey = equipmentKey();
            next.equipmentContainer = containerLink().copy();
        }
        return next;
    }

    final synchronized void receiveEquipment(int store, int ownerId) {
        EquipmentKey source = equipmentKey();
        equipmentKey = new EquipmentKey(source.id, UUID.randomUUID().toString(), store, ownerId, source);
    }

    final void writeEquipmentKey(ItemStoreRow row) {
        EquipmentKey current = equipmentKey();
        row.setInstanceId(current.id);
        row.setClaimKey(current.claim);
        row.setStoreType(current.store);
        row.setStoreOwner(current.owner);
        row.setTransferFrom(current::descendsFrom);
    }

    final void restoreEquipmentKey(ItemStoreRow row) {
        if (row.getInstanceId() > 0 && row.getClaimKey() != null) {
            equipmentKey = new EquipmentKey(row.getInstanceId(), row.getClaimKey(),
                    row.getStoreType(), row.getStoreOwner(), null);
        }
    }

    public Item copy() {
        Item ret = new Item(id, position, quantity, petid);
        ret.flag = flag;
        ret.owner = owner;
        ret.expiration = expiration;
        ret.inventoryItemId = inventoryItemId;
        ret.itemLog = new LinkedList<>(itemLog);
        return ret;
    }

    public void setPosition(short position) {
        this.position = position;
        if (this.pet != null) {
            this.pet.setPosition(position);
        }
    }

    public void setQuantity(short quantity) {
        this.quantity = quantity;
    }

    public int getItemId() {
        return id;
    }

    public int getCashId() {
        if (cashId == 0) {
            cashId = runningCashId.getAndIncrement();
        }
        return cashId;
    }

    public short getPosition() {
        return position;
    }

    public short getQuantity() {
        return quantity;
    }

    public InventoryType getInventoryType() {
        return ItemConstants.getInventoryType(id);
    }

    public byte getItemType() { // 1: equip, 3: pet, 2: other
        if (getPetId() > -1) {
            return 3;
        }
        return 2;
    }

    public String getOwner() {
        return owner;
    }

    public void setOwner(String owner) {
        this.owner = owner;
    }

    public int getPetId() {
        return petid;
    }

    @Override
    public int compareTo(Item other) {
        if (this.id < other.getItemId()) {
            return -1;
        } else if (this.id > other.getItemId()) {
            return 1;
        }
        return 0;
    }

    @Override
    public String toString() {
        return "Item: " + id + " quantity: " + quantity;
    }

    public List<String> getItemLog() {
        return Collections.unmodifiableList(itemLog);
    }

    public short getFlag() {
        return flag;
    }

    public void setFlag(short b) {
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        if (ii.isAccountRestricted(id)) {
            b |= ItemConstants.ACCOUNT_SHARING; // thanks Shinigami15 for noticing ACCOUNT_SHARING flag not being applied properly to items server-side
        }

        this.flag = b;
    }

    public long getExpiration() {
        return expiration;
    }

    public long getInventoryItemId() {
        return inventoryItemId;
    }

    public void setInventoryItemId(long inventoryItemId) {
        this.inventoryItemId = inventoryItemId;
    }

    public void setExpiration(long expire) {
        this.expiration = !ItemConstants.isPermanentItem(id) ? expire : ItemConstants.isPet(id) ? Long.MAX_VALUE : -1;
    }

    public int getSN() {
        return sn;
    }

    public void setSN(int sn) {
        this.sn = sn;
    }

    public String getGiftFrom() {
        return giftFrom;
    }

    public void setGiftFrom(String giftFrom) {
        this.giftFrom = giftFrom;
    }

    public Pet getPet() {
        return pet;
    }

    public boolean hasUntradeableFlag() {
        return (getFlag() & ItemConstants.UNTRADEABLE) != 0;
    }

    public boolean isUntradeable() {
        return hasUntradeableFlag() || (ItemInformationProvider.getInstance().isDropRestricted(getItemId())
                && !KarmaManipulator.hasKarmaFlag(this));
    }
}
