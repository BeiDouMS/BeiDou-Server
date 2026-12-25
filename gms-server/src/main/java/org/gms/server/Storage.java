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
package org.gms.server;

import org.gms.dao.JdbcStatements;
import org.gms.client.Client;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ItemFactory;
import org.gms.constants.game.GameConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.provider.Data;
import org.gms.provider.DataProvider;
import org.gms.provider.DataProviderFactory;
import org.gms.provider.DataTool;
import org.gms.provider.wz.WZFiles;
import org.gms.util.DatabaseConnection;
import org.gms.util.PacketCreator;
import org.gms.util.Pair;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.Lock;
import java.util.function.BooleanSupplier;
import java.util.concurrent.locks.ReentrantLock;

/**
 * @author Matze
 */
public class Storage {
    private static final Logger log = LoggerFactory.getLogger(Storage.class);
    private static final Map<Integer, Integer> trunkGetCache = new HashMap<>();
    private static final Map<Integer, Integer> trunkPutCache = new HashMap<>();

    private final int id;
    private int currentNpcid;
    private long meso;
    private volatile byte slots;
    private final Map<InventoryType, List<Item>> typeItems = new HashMap<>();
    private List<Item> items = new LinkedList<>();
    private final Lock lock = new ReentrantLock(true);

    private Storage(int id, byte slots, long meso) {
        this.id = id;
        this.slots = slots;
        this.meso = meso;
    }

    private static Storage create(int id, int world) throws SQLException {
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(Storage.class, "createInsertStorages"))) {
            ps.setInt(1, id);
            ps.setInt(2, world);
            ps.executeUpdate();
        }

        return loadOrCreateFromDB(id, world);
    }

    public static Storage loadOrCreateFromDB(int id, int world) {
        Storage ret;
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(Storage.class, "loadOrCreateFromDBSelectStorages"))) {
            ps.setInt(1, id);
            ps.setInt(2, world);

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    ret = new Storage(rs.getInt("storageid"), (byte) rs.getInt("slots"), rs.getLong("meso"));
                    for (Pair<Item, InventoryType> item : ItemFactory.STORAGE.loadItems(ret.id, false)) {
                        ret.items.add(item.getLeft());
                    }
                } else {
                    ret = create(id, world);
                }
            }

            return ret;
        } catch (SQLException ex) { // exceptions leading to deploy null storages found thanks to Jefe
            log.error("SQL error occurred when trying to load storage for accId {}, world {}", id, GameConstants.WORLD_NAMES[world], ex);
            throw new RuntimeException(ex);
        }
    }

    public byte getSlots() {
        return slots;
    }

    public boolean canGainSlots(int slots) {
        return slots > 0 && slots <= 48 - this.slots;
    }

    public boolean gainSlots(int slots) {
        return applyPurchasedSlots(this.slots, slots);
    }

    /** 在所属角色的存档锁内发布数据库已提交的仓库扩容，拒绝覆盖已变化的容量。 */
    public boolean applyPurchasedSlots(int expected, int slots) {
        lock.lock();
        try {
            if (this.slots == expected && canGainSlots(slots)) {
                slots += this.slots;
                this.slots = (byte) slots;
                return true;
            }

            return false;
        } finally {
            lock.unlock();
        }
    }

    public void saveToDB(Connection con) throws SQLException {
        // 与角色背包共用一个事务。不能在 DELETE 成功、后续 INSERT 失败时吞掉异常。
        List<Pair<Item, InventoryType>> itemsWithType = new ArrayList<>();
        byte capacity;
        long amount;
        lock.lock();
        try {
            capacity = slots;
            amount = meso;
            for (Item item : items) itemsWithType.add(new Pair<>(item, item.getInventoryType()));
        } finally {
            lock.unlock();
        }
        try (PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(Storage.class, "saveToDBUpdateStorages"))) {
            ps.setInt(1, capacity);
            ps.setLong(2, amount);
            ps.setInt(3, id);
            ps.executeUpdate();
        }
        ItemFactory.STORAGE.saveItems(itemsWithType, id, con);
    }

    public Item selectedItem(InventoryType type, int index) {
        lock.lock();
        try {
            List<Item> view = typeItems.get(type);
            if (view == null || index < 0 || index >= view.size() || index >= slots) return null;
            Item selected = view.get(index);
            return selected.getInventoryType() == type && items.contains(selected) ? selected : null;
        } finally {
            lock.unlock();
        }
    }

    public boolean whileOpen(BooleanSupplier action) {
        if (!lock.tryLock()) return false;
        try {
            return !typeItems.isEmpty() && action.getAsBoolean();
        } finally {
            lock.unlock();
        }
    }

    public boolean moveMeso(long withdrawal) {
        if (withdrawal == 0 || withdrawal == Long.MIN_VALUE || withdrawal > meso
                || (withdrawal < 0 && meso > Long.MAX_VALUE + withdrawal)) return false;
        meso -= withdrawal;
        return true;
    }

    public Item getItem(byte slot) {
        lock.lock();
        try {
            return items.get(slot);
        } finally {
            lock.unlock();
        }
    }

    public boolean takeOut(Item item) {
        lock.lock();
        try {
            boolean ret = items.remove(item);

            InventoryType type = item.getInventoryType();
            typeItems.put(type, new ArrayList<>(filterItems(type)));

            return ret;
        } finally {
            lock.unlock();
        }
    }

    public boolean store(Item item) {
        lock.lock();
        try {
            if (isFull()) { // thanks Optimist for noticing unrestricted amount of insertions here
                return false;
            }

            ItemFactory.STORAGE.receive(item, id);
            items.add(item);

            InventoryType type = item.getInventoryType();
            typeItems.put(type, new ArrayList<>(filterItems(type)));

            return true;
        } finally {
            lock.unlock();
        }
    }

    public List<Item> getItems() {
        lock.lock();
        try {
            return Collections.unmodifiableList(items);
        } finally {
            lock.unlock();
        }
    }

    private List<Item> filterItems(InventoryType type) {
        List<Item> storageItems = getItems();
        List<Item> ret = new LinkedList<>();

        for (Item item : storageItems) {
            if (item.getInventoryType() == type) {
                ret.add(item);
            }
        }
        return ret;
    }

    public byte getSlot(InventoryType type, byte slot) {
        lock.lock();
        try {
            byte ret = 0;
            List<Item> storageItems = getItems();
            for (Item item : storageItems) {
                if (item == typeItems.get(type).get(slot)) {
                    return ret;
                }
                ret++;
            }
            return -1;
        } finally {
            lock.unlock();
        }
    }

    public void sendStorage(Client c, int npcId) {
        if (c.getPlayer().getLevel() < 15) {
            c.getPlayer().dropMessage(1, "15级以后才可以使用仓库服务");
            c.sendPacket(PacketCreator.enableActions());
            return;
        }

        lock.lock();
        try {
            items.sort((o1, o2) -> {
                if (o1.getInventoryType().getType() < o2.getInventoryType().getType()) {
                    return -1;
                } else if (o1.getInventoryType() == o2.getInventoryType()) {
                    return 0;
                }
                return 1;
            });

            List<Item> storageItems = getItems();
            for (InventoryType type : InventoryType.values()) {
                typeItems.put(type, new ArrayList<>(storageItems));
            }

            currentNpcid = npcId;
            c.sendPacket(PacketCreator.getStorage(npcId, slots, storageItems, meso));
        } finally {
            lock.unlock();
        }
    }

    public void sendStored(Client c, InventoryType type) {
        lock.lock();
        try {
            c.sendPacket(PacketCreator.storeStorage(slots, type, typeItems.get(type)));
        } finally {
            lock.unlock();
        }
    }

    public void sendTakenOut(Client c, InventoryType type) {
        lock.lock();
        try {
            c.sendPacket(PacketCreator.takeOutStorage(slots, type, typeItems.get(type)));
        } finally {
            lock.unlock();
        }
    }

    static List<Item> copyItems(List<Item> source) {
        List<Item> copies = new ArrayList<>(source.size());
        for (Item item : source) {
            Item next = InventoryTransfer.copy(item);
            if (next == null) return null;
            copies.add(next);
        }
        return copies;
    }

    public boolean arrangeItems(Client c) {
        List<Item> snapshot;
        lock.lock();
        try {
            if (typeItems.isEmpty()) return false;
            snapshot = List.copyOf(items);
        } finally {
            lock.unlock();
        }
        // 排序会直接改数量和位置。只处理副本，原清单可供存档读取，宠物复制不持锁。
        List<Item> copies = copyItems(snapshot);
        if (copies == null) return false;
        StorageInventory msi = new StorageInventory(c, copies);
        msi.mergeItems();
        List<Item> sorted = msi.sortItems();
        boolean success = c.getPlayer().transferStorage(0, () -> whileOpen(() -> {
            if (!items.equals(snapshot)) return false;
            items = sorted;
            for (InventoryType type : InventoryType.values()) typeItems.put(type, new ArrayList<>(items));
            return true;
        }));
        if (success) c.sendPacket(PacketCreator.arrangeStorage(slots, sorted));
        return success;
    }

    public long getMeso() {
        return meso;
    }

    public void setMeso(long meso) {
        if (meso < 0) {
            throw new RuntimeException();
        }
        this.meso = meso;
    }

    public void sendMeso(Client c) {
        c.sendPacket(PacketCreator.mesoStorage(slots, meso));
    }

    public int getStoreFee() {  // thanks to GabrielSin
        int npcId = currentNpcid;
        Integer fee = trunkPutCache.get(npcId);
        if (fee == null) {
            fee = 100;

            DataProvider npc = DataProviderFactory.getDataProvider(WZFiles.NPC);
            Data npcData = npc.getData(npcId + ".img");
            if (npcData != null) {
                fee = DataTool.getIntConvert("info/trunkPut", npcData, 100);
            }

            trunkPutCache.put(npcId, fee);
        }

        return fee;
    }

    public int getTakeOutFee() {
        int npcId = currentNpcid;
        Integer fee = trunkGetCache.get(npcId);
        if (fee == null) {
            fee = 0;

            DataProvider npc = DataProviderFactory.getDataProvider(WZFiles.NPC);
            Data npcData = npc.getData(npcId + ".img");
            if (npcData != null) {
                fee = DataTool.getIntConvert("info/trunkGet", npcData, 0);
            }

            trunkGetCache.put(npcId, fee);
        }

        return fee;
    }

    public boolean isFull() {
        lock.lock();
        try {
            return items.size() >= slots;
        } finally {
            lock.unlock();
        }
    }

    public void close() {
        lock.lock();
        try {
            typeItems.clear();
        } finally {
            lock.unlock();
        }
    }

}
