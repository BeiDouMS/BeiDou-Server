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

import org.gms.dao.model.StoreRow;
import org.gms.service.CharacterDataStore;
import org.gms.service.persistence.PetDataService;

import org.gms.client.Character;
import org.gms.util.CashIdGenerator;
import org.gms.constants.game.ExpTable;
import org.gms.server.ItemInformationProvider;
import org.gms.server.movement.AbsoluteLifeMovement;
import org.gms.server.movement.LifeMovement;
import org.gms.server.movement.LifeMovementFragment;
import org.gms.util.PacketCreator;
import org.gms.util.Pair;

import java.awt.*;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * @author Matze
 */
public class Pet extends Item {
    private String name;
    private int uniqueid;
    private int tameness = 0;
    private byte level = 1;
    private int fullness = 100;
    private int Fh;
    private volatile Point pos;
    private int stance;
    private volatile boolean summoned;
    private int petAttribute = 0;
    // 已知数据库状态和本次事务尝试分别保留，不能因回滚或迟到的回执丢掉更新。
    private State persisted;
    private State pending;

    private record State(int petId, String name, int level, int tameness, int fullness,
                         boolean summoned, int flags) {
        static State read(int petId, StoreRow row) throws SQLException {
            if (row == null) throw new SQLException(null, "02000");
            return new State(petId, row.getString("name"), row.getInt("level"), row.getInt("closeness"),
                    row.getInt("fullness"), row.getInt("summoned") == 1, row.getInt("flag"));
        }
    }
    // 2026-12-07: 192宠物拾取3s去重时间戳(内存态)。
    private long lastTryPickUp = 0;

    public enum PetAttribute {
        OWNER_SPEED(0x01);

        private final int i;

        PetAttribute(int i) {
            this.i = i;
        }

        public int getValue() {
            return i;
        }
    }

    private Pet(int id, short position, int uniqueid) {
        super(id, position, (short) 1);
        this.uniqueid = uniqueid;
        this.pos = new Point(0, 0);
    }

    public static Pet loadFromDb(int itemid, short position, int petid) {
        Pet ret = new Pet(itemid, position, petid);
        try (var store = PetDataService.open()) { // Get the pet details...

            State saved = State.read(petid, StoreRow.required(store.loadFromDbSelectPets(petid)));
            ret.setName(saved.name());
            ret.setTameness(Math.min(saved.tameness(), 30000));
            ret.setLevel((byte) Math.min(saved.level(), 30));
            ret.setFullness(Math.min(saved.fullness(), 100));
            ret.setSummoned(saved.summoned());
            ret.setPetAttribute(saved.flags());
            ret.persisted = saved;
            return ret;
        } catch (SQLException e) {
            e.printStackTrace();
            return null;
        }
    }

    public static void deleteFromDb(Character owner, int petid) {
        try {
            // 宠物基础数据删除后，petignores 会通过外键级联清理，这里同步移除角色内存中的缓存。
            owner.deletePetExcludedData(petid);
            CashIdGenerator.freeCashId(petid);
        } catch (Exception ex) {
            ex.printStackTrace();
        }
    }

    private synchronized State snapshot() {
        return new State(uniqueid, name, level, tameness, fullness, summoned, petAttribute);
    }

    private synchronized boolean dirty() {
        return pending != null || !snapshot().equals(persisted);
    }

    private synchronized void confirmed(State saved) {
        // 对象身份区分内容相同的两次保存，即使回执迟到也只确认对应版本。
        if (pending == saved) {
            persisted = saved;
            pending = null;
        }
    }

    /** 调用方已按 petid 持有数据库行锁；与独立喂养、召唤写入串行后再取最新值。 */
    private synchronized State stage(State observed) throws SQLException {
        State next = snapshot();
        if (next.petId() != observed.petId() || (!observed.equals(persisted)
                && !observed.equals(pending) && !observed.equals(next))) {
            throw new SQLException(null, "40001");
        }
        persisted = observed;
        pending = next;
        return next;
    }

    /** 角色主存档共用一条连接，不借新连接，不自行提交。调用方只在 commit 成功后执行回执。 */
    public static Runnable saveToDb(Connection con, List<Pet> pets) throws SQLException {
        if (con.getAutoCommit()) throw new SQLException(null, "25000");
        var ordered = new TreeMap<Integer, Pet>();
        for (Pet pet : pets) {
            int id = pet.getUniqueId();
            Pet other = ordered.putIfAbsent(id, pet);
            // 现金栏和已召唤列表通常是同一实例；独立副本谁更新无法判定，拒绝覆盖。
            if (id <= 0 || (other != null && other != pet)) throw new SQLException(null, "40001");
        }
        var receipts = new ArrayList<Runnable>();
        var store = PetDataService.using(con);
        for (var entry : ordered.entrySet()) {
            Pet pet = entry.getValue();
            if (!pet.dirty()) continue;
            int id = entry.getKey();
            State observed = State.read(id, store.lockPet(id));
            State next = pet.stage(observed);
            if (!observed.equals(next) && store.saveToDbUpdatePets(next.name(), next.level(), next.tameness(),
                    next.fullness(), next.summoned() ? 1 : 0, next.flags(), id) != 1) {
                throw new SQLException(null, "40001");
            }
            receipts.add(() -> pet.confirmed(next));
        }
        return () -> receipts.forEach(Runnable::run);
    }

    /** 独立宠物操作仍立即结算，失败时保留快照供下一次角色存档重试。 */
    public void saveToDb() {
        if (!dirty()) return;
        try (var store = PetDataService.open();
             var tx = new CharacterDataStore.SaveTransaction(store.connection())) {
            var saved = saveToDb(store.connection(), List.of(this));
            tx.commit();
            saved.run();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public static int createPet(int itemid) {
        try (var store = PetDataService.open()) {
            int ret = CashIdGenerator.generateCashId();
            store.createPetInsertPets(ret, ItemInformationProvider.getInstance().getName(itemid));
            return ret;
        } catch (SQLException e) {
            e.printStackTrace();
            return -1;
        }
    }

    public static int createPet(int itemid, byte level, int tameness, int fullness) {
        try (var store = PetDataService.open()) {
            int ret = CashIdGenerator.generateCashId();
            store.createPetInsertPets2(ret, ItemInformationProvider.getInstance().getName(itemid), level, tameness, fullness);
            return ret;
        } catch (SQLException e) {
            e.printStackTrace();
            return -1;
        }
    }

    public String getName() {
        return name;
    }

    public synchronized void setName(String name) {
        this.name = name;
    }

    public synchronized int getUniqueId() {
        return uniqueid;
    }

    public synchronized void setUniqueId(int id) {
        this.uniqueid = id;
    }

    public int getTameness() {
        return tameness;
    }

    public synchronized void setTameness(int tameness) {
        this.tameness = tameness;
    }

    public byte getLevel() {
        return level;
    }

    public void gainTamenessFullness(Character owner, int incTameness, int incFullness, int type) {
        gainTamenessFullness(owner, incTameness, incFullness, type, false);
    }

    public void gainTamenessFullness(Character owner, int incTameness, int incFullness, int type, boolean forceEnjoy) {
        byte slot = owner.getPetIndex(this);
        boolean enjoyed;

        int gainedLevels = 0;
        synchronized (this) {
            //will NOT increase pet's tameness if tried to feed pet with 100% fullness
            // unless forceEnjoy == true (cash shop)
            if (fullness < 100 || incFullness == 0 || forceEnjoy) {   //incFullness == 0: command given
                int newFullness = fullness + incFullness;
                if (newFullness > 100) {
                    newFullness = 100;
                }
                fullness = newFullness;

                if (incTameness > 0 && tameness < 30000) {
                    int newTameness = tameness + incTameness;
                    if (newTameness > 30000) {
                        newTameness = 30000;
                    }

                    tameness = newTameness;
                    while (newTameness >= ExpTable.getTamenessNeededForLevel(level)) {
                        level += 1;
                        gainedLevels++;
                    }
                }

                enjoyed = true;
            } else {
                int newTameness = tameness - 1;
                if (newTameness < 0) {
                    newTameness = 0;
                }

                tameness = newTameness;
                if (level > 1 && newTameness < ExpTable.getTamenessNeededForLevel(level - 1)) {
                    level -= 1;
                }

                enjoyed = false;
            }
        }
        // 不在宠物监视器内调用角色、地图或持有数据库连接。
        for (int i = 0; i < gainedLevels; i++) {
            owner.sendPacket(PacketCreator.showOwnPetLevelUp(slot));
            owner.getMap().broadcastMessage(PacketCreator.showPetLevelUp(owner, slot));
        }
        owner.getMap().broadcastMessage(PacketCreator.petFoodResponse(owner.getId(), slot, enjoyed, owner.hasPetChatballoon(slot)));
        saveToDb();

        Item petz = owner.getInventory(InventoryType.CASH).getItem(getPosition());
        if (petz != null) {
            owner.forceUpdateItem(petz);
        }
    }

    public synchronized void setLevel(byte level) {
        this.level = level;
    }

    public int getFullness() {
        return fullness;
    }

    public synchronized void setFullness(int fullness) {
        this.fullness = fullness;
    }

    public int getFh() {
        return Fh;
    }

    public void setFh(int Fh) {
        this.Fh = Fh;
    }

    public Point getPos() {
        return pos;
    }

    public void setPos(Point pos) {
        this.pos = pos;
    }

    public int getStance() {
        return stance;
    }

    public void setStance(int stance) {
        this.stance = stance;
    }

    public boolean isSummoned() {
        return summoned;
    }

    public synchronized void setSummoned(boolean yes) {
        this.summoned = yes;
    }

    public int getPetAttribute() {
        return this.petAttribute;
    }

    private synchronized void setPetAttribute(int flag) {
        this.petAttribute = flag;
    }

    public void addPetAttribute(Character owner, PetAttribute flag) {
        synchronized (this) { this.petAttribute |= flag.getValue(); }
        saveToDb();

        Item petz = owner.getInventory(InventoryType.CASH).getItem(getPosition());
        if (petz != null) {
            owner.forceUpdateItem(petz);
        }
    }

    public void removePetAttribute(Character owner, PetAttribute flag) {
        synchronized (this) { this.petAttribute &= ~flag.getValue(); }
        saveToDb();

        Item petz = owner.getInventory(InventoryType.CASH).getItem(getPosition());
        if (petz != null) {
            owner.forceUpdateItem(petz);
        }
    }

    // 2026-12-07: 192宠物拾取3s去重。
    public long getLastTryPickUp() { return lastTryPickUp; }
    public void setLastTryPickUp(long t) { this.lastTryPickUp = t; }

    public Pair<Integer, Boolean> canConsume(int itemId) {
        return ItemInformationProvider.getInstance().canPetConsume(this.getItemId(), itemId);
    }

    public void updatePosition(List<LifeMovementFragment> movement) {
        for (LifeMovementFragment move : movement) {
            if (move instanceof LifeMovement) {
                if (move instanceof AbsoluteLifeMovement absolute) {
                    this.setPos(absolute.getPosition());
                    // 绳梯动作没有落脚平台，离开时下一个绝对移动片段会恢复平台号。
                    this.setFh((absolute.getNewstate() & ~1) == 30 ? 0 : absolute.getFh());
                }
                this.setStance(((LifeMovement) move).getNewstate());
            }
        }
    }
}
