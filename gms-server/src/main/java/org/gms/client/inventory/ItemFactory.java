/*
 This file is part of the OdinMS Maple Story Server
 Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc>
 Matthias Butz <matze@odinms.de>
 Jan Christian Meyer <vimes@odinms.de>

 This program is free software: you can redistribute it and/or modify
 it under the terms of the GNU Affero General Public License version 3
 as published by the Free Software Foundation. You may not use, modify
 or distribute this program under any other version of the
 GNU Affero General Public License.

 This program is distributed in the hope that it will be useful,
 but WITHOUT ANY WARRANTY; without even the implied warranty of
 MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 GNU Affero General Public License for more details.

 You should have received a copy of the GNU Affero General Public License
 along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.gms.client.inventory;

import org.gms.dao.BorrowedMapper;
import org.gms.dao.entity.ItemStoreRow;
import org.gms.dao.mapper.ItemStoreMapper;
import org.gms.service.ItemStoreService;
import org.gms.service.ItemContainerVersion;
import org.gms.util.DatabaseConnection;
import org.gms.util.Pair;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

/**
 * @author Flav
 */
public enum ItemFactory {

    INVENTORY(1, false),
    STORAGE(2, true),
    CASH_EXPLORER(3, true),
    CASH_CYGNUS(4, true),
    CASH_ARAN(5, true),
    MERCHANT(6, false),
    CASH_OVERALL(7, true),
    MARRIAGE_GIFTS(8, false),
    DUEY(9, false),
    // 2026-11-30 收纳背包（5 类独立额外储物空间，per-character；account=false → keyed by characterid）。
    BAG_EQUIP(10, false), BAG_USE(11, false), BAG_SETUP(12, false), BAG_ETC(13, false), BAG_CASH(14, false),
    // 15、16 用于拍卖和 MTS 寄存。神之子商城按账号独立存储。
    CASH_ZERO(17, true);

    private final int value;
    private final boolean account;

    private static final int lockCount = 400;
    private static final Lock[] locks = new Lock[lockCount];  // thanks Masterrulax for pointing out a bottleneck issue here

    static {
        for (int i = 0; i < lockCount; i++) {
            locks[i] = new ReentrantLock(true);
        }
    }

    ItemFactory(int value, boolean account) {
        this.value = value;
        this.account = account;
    }

    /** 只在服务端已经确认接收的目标容器，或待提交的独立副本上调用。 */
    public void receive(Item item, int ownerId) {
        if (item instanceof Equip && ownerId > 0) item.receiveEquipment(value, ownerId);
    }

    public boolean isAccountStore() {
        return account;
    }

    public int getValue() {
        return value;
    }

    /**
     * 按账号id or 角色id加载物品
     *
     * @param id 账号id or 角色id。注意：如果是仓库，这个id是storageId，而非账号id
     * @param login 是否是已装备
     * @return 物品信息
     * @throws SQLException 查询异常
     */
    public List<Pair<Item, InventoryType>> loadItems(int id, boolean login) throws SQLException {
        return loadItems(id, login, null);
    }

    public List<Pair<Item, InventoryType>> loadItems(int id, boolean login, ItemContainerVersion version)
            throws SQLException {
        try (Connection con = DatabaseConnection.getConnection()) {
            return loadItems(con, id, login, version);
        }
    }

    public List<Pair<Item, InventoryType>> loadItems(Connection con, int id, boolean login) throws SQLException {
        return loadItems(con, id, login, null);
    }

    public List<Pair<Item, InventoryType>> loadItems(Connection con, int id, boolean login, ItemContainerVersion version)
            throws SQLException {
        List<Pair<Item, InventoryType>> items = new ArrayList<>();
        List<ItemStoreRow> rows = ItemStoreService.load(con, this, id, filter(login), version);
        Set<Long> seen = new HashSet<>();
        for (ItemStoreRow row : rows) {
            // 明细表历史上只有普通索引。异常重复关联必须拒绝，避免读取后再保存时复制物品。
            if (!seen.add(row.getInventoryItemId())) throw new SQLException();
            InventoryType type = InventoryType.getByType((byte) row.getInventoryType());
            if (type == InventoryType.EQUIP || type == InventoryType.EQUIPPED) {
                if (row.getInstanceId() <= 0 || row.getClaimKey() == null || row.getQuantity() != 1) {
                    throw new SQLException("Unverified equipment in " + name());
                }
                Equip equip = loadEquip(row);
                // 领取货架和快递各自持有整单销账凭据，其余装备随显式移交携带原持有者。
                if (version != null && this != MERCHANT && this != DUEY) equip.loadedIn(version);
                items.add(new Pair<>(equip, type));
                continue;
            }
            int bundles = this == MERCHANT ? row.getBundles() : 1;
            if (bundles <= 0) continue;
            int petId = row.getPetId() == null ? -1 : row.getPetId();
            short position = this == MERCHANT ? (byte) row.getPosition() : (short) row.getPosition();
            Item item = new Item(row.getItemId(), position, (short) (bundles * row.getQuantity()), petId);
            if (this == STORAGE && petId > 0 && item.getPetId() != petId) {
                throw new SQLException("Incomplete pet record in " + name());
            }
            item.setOwner(row.getOwner());
            item.setExpiration(row.getExpiration());
            item.setGiftFrom(row.getGiftFrom());
            item.setFlag((short) row.getFlag());
            items.add(new Pair<>(item, type));
        }
        return items;
    }

    private static Integer filter(boolean login) {
        return login ? (int) InventoryType.EQUIPPED.getType() : null;
    }

    public static List<Pair<Item, Integer>> loadEquippedItems(int id, boolean isAccount, boolean login) throws SQLException {
        List<Pair<Item, Integer>> items = new ArrayList<>();
        try (Connection con = DatabaseConnection.getConnection()) {
            List<ItemStoreRow> rows = BorrowedMapper.call(con, ItemStoreMapper.class,
                    mapper -> mapper.loadEquipped(isAccount, id, filter(login)));
            Set<Long> seen = new HashSet<>();
            for (ItemStoreRow row : rows) {
                if (!seen.add(row.getInventoryItemId()) || row.getQuantity() != 1) {
                    throw new SQLException("Invalid equipment snapshot");
                }
                items.add(new Pair<>(loadEquip(row), row.getCharacterId()));
            }
        }
        return items;
    }

    public void saveItems(List<Pair<Item, InventoryType>> items, int id, Connection con) throws SQLException {
        saveItems(items, null, id, con);
    }

    public void saveItems(List<Pair<Item, InventoryType>> items, List<Short> bundlesList, int id, Connection con) throws SQLException {
        saveItems(items, bundlesList, id, con, new ItemContainerVersion(), new ItemContainerVersion.Batch());
    }

    public void saveItems(List<Pair<Item, InventoryType>> items, int id, Connection con, ItemContainerVersion version,
                          ItemContainerVersion.Batch versions) throws SQLException {
        saveItems(items, null, id, con, version, versions);
    }

    public void saveItems(List<Pair<Item, InventoryType>> items, List<Short> bundlesList, int id, Connection con,
                          ItemContainerVersion version, ItemContainerVersion.Batch versions) throws SQLException {
        var expected = version.snapshot();
        if (versions == null && !con.getAutoCommit()) throw new SQLException("Missing parent item transaction");
        var batch = versions == null ? new ItemContainerVersion.Batch() : versions;
        Lock lock = locks[Math.floorMod(id, lockCount)];
        lock.lock();
        try {
            if (this == MERCHANT && !items.isEmpty() && (bundlesList == null || bundlesList.size() != items.size())) {
                throw new SQLException();
            }
            List<ItemStoreRow> rows = new ArrayList<>(items.size());
            for (Pair<Item, InventoryType> pair : items) {
                ItemStoreRow row = snapshot(pair.getLeft(), pair.getRight());
                if (row.getInstanceId() > 0) batch.track(row.getInstanceId(), pair.getLeft().containerLink(), expected);
                if (this == MERCHANT) row.setBundles(bundlesList.get(rows.size()));
                rows.add(row);
            }
            ItemStoreService.replace(con, value, account, id, rows, expected, batch);
        } finally {
            lock.unlock();
        }
    }

    static ItemStoreRow snapshot(Item item, InventoryType type) {
        ItemStoreRow row = new ItemStoreRow();
        row.setItemId(item.getItemId());
        row.setInventoryType(type.getType());
        row.setPosition(item.getPosition());
        row.setQuantity(item.getQuantity());
        row.setOwner(item.getOwner());
        row.setPetId(item.getPetId());
        row.setFlag(item.getFlag());
        row.setExpiration(item.getExpiration());
        row.setGiftFrom(item.getGiftFrom());
        if (type != InventoryType.EQUIP && type != InventoryType.EQUIPPED) return row;

        Equip equip = (Equip) item;
        equip.writeEquipmentKey(row);
        row.setUpgradeSlots(equip.getUpgradeSlots());
        row.setEquipLevel(equip.getLevel());
        row.setStr(equip.getStr());
        row.setDex(equip.getDex());
        row.setIntelligence(equip.getInt());
        row.setLuk(equip.getLuk());
        row.setHp(equip.getHp());
        row.setMp(equip.getMp());
        row.setWatk(equip.getWatk());
        row.setMatk(equip.getMatk());
        row.setWdef(equip.getWdef());
        row.setMdef(equip.getMdef());
        row.setAcc(equip.getAcc());
        row.setAvoid(equip.getAvoid());
        row.setHands(equip.getHands());
        row.setSpeed(equip.getSpeed());
        row.setJump(equip.getJump());
        row.setVicious(equip.getVicious());
        row.setItemLevel(equip.getItemLevel());
        row.setItemExp(equip.getItemExp());
        row.setRingId(equip.getRingId());
        row.setPotential1(equip.getPotential1());
        row.setPotential2(equip.getPotential2());
        row.setPotential3(equip.getPotential3());
        row.setBonusPotential1(equip.getBonusPotential1());
        row.setBonusPotential2(equip.getBonusPotential2());
        row.setBonusPotential3(equip.getBonusPotential3()); // 2026-11-25 D2 第6槽
        row.setPotState(equip.getPotState());        // 2026-11-25 197 独立品级
        row.setAddState(equip.getAddState());
        row.setSpark(equip.getSpark());
        row.setSoul(equip.getSoul());
        row.setStarForce(equip.getStarForce());
        row.setAnvilItemId(equip.getAnvilItemId());
        row.setAndroidAppearance(equip.getAndroidAppearance());
        // 197 武器突破值三列（V1.11.30）。
        row.setLimitBreak(equip.getLimitBreak());
        row.setAddLimitPoint(equip.getAddLimitPoint());
        row.setAddLimitNum(equip.getAddLimitNum());
        // 2026-12-02 符文装备实例级 4 列落库（V1.11.42）；顺序与 INSERT 列清单、load 读取严格一致。
        row.setArcLevel(equip.getArcLevel());
        row.setArcExp(equip.getArcExp());
        row.setAutLevel(equip.getAutLevel());
        row.setAutExp(equip.getAutExp());
        // 2026-11-25 缺口2：19 维火花落库（V1.11.35）；NirvanaFlame 永不为 null（Equip 字段默认零值容器）。
        // 顺序与 INSERT 列顺序、NirvanaFlame.java:30-48 字段顺序三者严格一致（本轮因符文 4 列整体后移 4 位）。
        NirvanaFlame f = equip.getNirvanaFlame();
        row.setNstr(f.getNstr());
        row.setNdex(f.getNdex());
        row.setNint(f.getNint());
        row.setNluk(f.getNluk());
        row.setNhp(f.getNhp());
        row.setNmp(f.getNmp());
        row.setNwatk(f.getNwatk());
        row.setNmatk(f.getNmatk());
        row.setNwdef(f.getNwdef());
        row.setNmdef(f.getNmdef());
        row.setNacc(f.getNacc());
        row.setNavoid(f.getNavoid());
        row.setNhands(f.getNhands());
        row.setNspeed(f.getNspeed());
        row.setNjump(f.getNjump());
        row.setNbossDamage(f.getNbossDamage());
        row.setNignorePDR(f.getNignorePDR());
        row.setNtotalDamage(f.getNtotalDamage());
        row.setNallStat(f.getNallStat());

        row.setSfBonusStreak(equip.getSfBonusStreak());
        row.setSfTrace(equip.getSfTrace());
        row.setPotOptionLevel(equip.getPotOptionLevel());
        row.setAddOptionLevel(equip.getAddOptionLevel());

        row.setSoulEnchanter(equip.getSoulEnchanter());
        row.setSoulOption(equip.getSoulOption());
        row.setSoulSkill(equip.getSoulSkill());
        return row;
    }

    private static Equip loadEquip(ItemStoreRow row) {
        Equip equip = new Equip(row.getItemId(), (short) row.getPosition());
        equip.setOwner(row.getOwner());
        equip.setQuantity((short) row.getQuantity());
        equip.setAcc((short) row.getAcc());
        equip.setAvoid((short) row.getAvoid());
        equip.setDex((short) row.getDex());
        equip.setHands((short) row.getHands());
        equip.setHp((short) row.getHp());
        equip.setInt((short) row.getIntelligence());
        equip.setJump((short) row.getJump());
        equip.setVicious((short) row.getVicious());
        equip.setFlag((short) row.getFlag());
        equip.setLuk((short) row.getLuk());
        equip.setMatk((short) row.getMatk());
        equip.setMdef((short) row.getMdef());
        equip.setMp((short) row.getMp());
        equip.setSpeed((short) row.getSpeed());
        equip.setStr((short) row.getStr());
        equip.setWatk((short) row.getWatk());
        equip.setWdef((short) row.getWdef());
        equip.setUpgradeSlots((byte) row.getUpgradeSlots());
        equip.setLevel((byte) row.getEquipLevel());
        equip.setItemExp(row.getItemExp());
        equip.setItemLevel((byte) row.getItemLevel());
        equip.setPotential1(row.getPotential1());
        equip.setPotential2(row.getPotential2());
        equip.setPotential3(row.getPotential3());
        equip.setBonusPotential1(row.getBonusPotential1());
        equip.setBonusPotential2(row.getBonusPotential2());
        equip.setBonusPotential3(row.getBonusPotential3()); // 2026-11-25 D2 第6槽
        // 2026-11-25 197 独立品级字段：主/附加潜能 state（0=无，1..4/17..20）。
        equip.setPotState(row.getPotState());
        equip.setAddState(row.getAddState());
        // ⑦ 095 强化三件套：从 inventoryequipment 新增列装载（缺列时 DB 已 ALTER 补上）。
        equip.setSpark(row.getSpark());
        equip.setSoul(row.getSoul());
        // V1.11.84：灵魂武器 3 列（DEFAULT 0 兼容老装备）。
        equip.setSoulEnchanter(row.getSoulEnchanter());
        equip.setSoulOption(row.getSoulOption());
        equip.setSoulSkill(row.getSoulSkill());
        equip.setStarForce(row.getStarForce());
        // V1.11.83：星之力/潜能元数据 4 列（DEFAULT 0 兼容老装备）。
        equip.setSfBonusStreak(row.getSfBonusStreak());
        equip.setSfTrace(row.getSfTrace());
        equip.setPotOptionLevel(row.getPotOptionLevel());
        equip.setAddOptionLevel(row.getAddOptionLevel());
        equip.setAnvilItemId(row.getAnvilItemId());
        equip.restoreAndroidAppearance(row.getAndroidAppearance());
        // 197 武器突破值：V1.11.30 三列（DEFAULT 0，旧装备读出 0 即无突破属性）。
        equip.setLimitBreak(row.getLimitBreak());
        equip.setAddLimitPoint(row.getAddLimitPoint());
        equip.setAddLimitNum(row.getAddLimitNum());
        // 2026-12-02 符文装备实例级：从 inventoryequipment 4 列装载（V1.11.42，DEFAULT 0）。
        // 老装备列值为 0 ⇒ Equip 字段默认 0 语义一致；普通装备无符文 ⇒ 后续不触发任何加成/重算（零回归）。
        equip.setArcLevel(row.getArcLevel());
        equip.setArcExp(row.getArcExp());
        equip.setAutLevel(row.getAutLevel());
        equip.setAutExp(row.getAutExp());
        // 2026-11-25 缺口2：从 inventoryequipment 的 19 列装载火花（V1.11.35）。
        // DEFAULT 0 ⇒ 老装备读出零值容器，与 Equip 字段默认值语义一致。
        NirvanaFlame flame = new NirvanaFlame();
        flame.setNstr((short) row.getNstr());
        flame.setNdex((short) row.getNdex());
        flame.setNint((short) row.getNint());
        flame.setNluk((short) row.getNluk());
        flame.setNhp((short) row.getNhp());
        flame.setNmp((short) row.getNmp());
        flame.setNwatk((short) row.getNwatk());
        flame.setNmatk((short) row.getNmatk());
        flame.setNwdef((short) row.getNwdef());
        flame.setNmdef((short) row.getNmdef());
        flame.setNacc((short) row.getNacc());
        flame.setNavoid((short) row.getNavoid());
        flame.setNhands((short) row.getNhands());
        flame.setNspeed((short) row.getNspeed());
        flame.setNjump((short) row.getNjump());
        flame.setNbossDamage((short) row.getNbossDamage());
        flame.setNignorePDR((short) row.getNignorePDR());
        flame.setNtotalDamage((short) row.getNtotalDamage());
        flame.setNallStat((short) row.getNallStat());
        equip.setNirvanaFlame(flame);
        equip.setExpiration(row.getExpiration());
        equip.setGiftFrom(row.getGiftFrom());
        equip.setRingId(row.getRingId());
        equip.restoreEquipmentKey(row);
        equip.setInventoryItemId(row.getInventoryItemId());

        return equip;
    }
}
