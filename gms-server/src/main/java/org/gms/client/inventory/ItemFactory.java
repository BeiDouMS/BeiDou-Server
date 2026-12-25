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

import org.gms.util.DatabaseConnection;
import org.gms.util.Pair;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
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
    BAG_EQUIP(10, false), BAG_USE(11, false), BAG_SETUP(12, false), BAG_ETC(13, false), BAG_CASH(14, false);
    /**
     * 显式列名 INSERT：避免 inventoryequipment 后续 ADD COLUMN（DEFAULT）后
     * 隐式 VALUES 列数漂移（历史：V1.11.7 潜能、spark/soul/starForce）。
     * 占位符 61 个，与 setEquipInsertParams 一一对应（含 anvilItemId、limitBreak 三列、
     * 2026-12-02 符文 4 列 arcLevel/arcExp/autLevel/autExp 与火花 19 列）。
     */
    private static final String INSERT_INVENTORY_EQUIPMENT =
            "INSERT INTO `inventoryequipment` ("
                    + "`inventoryitemid`, `upgradeslots`, `level`, `str`, `dex`, `int`, `luk`, "
                    + "`hp`, `mp`, `watk`, `matk`, `wdef`, `mdef`, `acc`, `avoid`, `hands`, "
                    + "`speed`, `jump`, `locked`, `vicious`, `itemlevel`, `itemexp`, `ringid`, "
                    + "`potential1`, `potential2`, `potential3`, `bonusPotential1`, `bonusPotential2`, `bonusPotential3`, "
                    + "`potState`, `addState`, `spark`, `soul`, `starForce`, `anvilItemId`, "
                    + "`limitBreak`, `addLimitPoint`, `addLimitNum`, "
                    // 2026-12-02 符文装备实例级 4 列（V1.11.42__arcane_force_equip_columns.sql，DEFAULT 0 兼容老库）：
                    // 位置紧随突破三列，save/load 与 Equip 字段一一对应。
                    + "`arcLevel`, `arcExp`, `autLevel`, `autExp`, "
                    // 2026-11-25 缺口2：火花 19 维（V1.11.35__nirvana_flame.sql），
                    // 与 NirvanaFlame.java:30-48 字段逐字对应；DEFAULT 0 兼容旧库列缺失后的补列。
                    + "`nstr`, `ndex`, `nint`, `nluk`, `nhp`, `nmp`, `nwatk`, `nmatk`, `nwdef`, `nmdef`, "
                    + "`nacc`, `navoid`, `nhands`, `nspeed`, `njump`, `nbossDamage`, `nignorePDR`, `ntotalDamage`, `nallStat`"
                    + ") VALUES (" + String.join(",", java.util.Collections.nCopies(61, "?")) + ")";

    /**
     * 显式列名 INSERT inventoryitems（2026-12-17 修复 "Column count doesn't match value count"）。
     * 历史写法 `INSERT INTO inventoryitems VALUES (DEFAULT, ?, x12)` 靠位置列数，
     * 数据库新增 efftinthue/efftintchroma/efftintbright(DEFAULT 0) 后从 13 列变 16 列，
     * 导致保存角色时 SQLException。改为显式列出 13 个业务列，新增列自动走 DEFAULT，
     * 与上方 INSERT_INVENTORY_EQUIPMENT 的防漂移策略一致。
     */
    private static final String INSERT_INVENTORY_ITEMS =
            "INSERT INTO `inventoryitems` ("
                    + "`type`, `characterid`, `accountid`, `itemid`, `inventorytype`, "
                    + "`position`, `quantity`, `owner`, `petid`, `flag`, `expiration`, `giftFrom`"
                    + ") VALUES (" + String.join(",", java.util.Collections.nCopies(12, "?")) + ")";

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
        if (value != 6) {
            return loadItemsCommon(id, login);
        } else {
            return loadItemsMerchant(id, login);
        }
    }

    public void saveItems(List<Pair<Item, InventoryType>> items, int id, Connection con) throws SQLException {
        saveItems(items, null, id, con);
    }

    public void saveItems(List<Pair<Item, InventoryType>> items, List<Short> bundlesList, int id, Connection con) throws SQLException {
        // thanks Arufonsu, MedicOP, BHB for pointing a "synchronized" bottleneck here

        if (value != 6) {
            saveItemsCommon(items, id, con);
        } else {
            saveItemsMerchant(items, bundlesList, id, con);
        }
    }

    private static Equip loadEquipFromResultSet(ResultSet rs) throws SQLException {
        Equip equip = new Equip(rs.getInt("itemid"), (short) rs.getInt("position"));
        equip.setOwner(rs.getString("owner"));
        equip.setQuantity((short) rs.getInt("quantity"));
        equip.setAcc((short) rs.getInt("acc"));
        equip.setAvoid((short) rs.getInt("avoid"));
        equip.setDex((short) rs.getInt("dex"));
        equip.setHands((short) rs.getInt("hands"));
        equip.setHp((short) rs.getInt("hp"));
        equip.setInt((short) rs.getInt("int"));
        equip.setJump((short) rs.getInt("jump"));
        equip.setVicious((short) rs.getInt("vicious"));
        equip.setFlag((short) rs.getInt("flag"));
        equip.setLuk((short) rs.getInt("luk"));
        equip.setMatk((short) rs.getInt("matk"));
        equip.setMdef((short) rs.getInt("mdef"));
        equip.setMp((short) rs.getInt("mp"));
        equip.setSpeed((short) rs.getInt("speed"));
        equip.setStr((short) rs.getInt("str"));
        equip.setWatk((short) rs.getInt("watk"));
        equip.setWdef((short) rs.getInt("wdef"));
        equip.setUpgradeSlots((byte) rs.getInt("upgradeslots"));
        equip.setLevel(rs.getByte("level"));
        equip.setItemExp(rs.getInt("itemexp"));
        equip.setItemLevel(rs.getByte("itemlevel"));
        equip.setPotential1(rs.getInt("potential1"));
        equip.setPotential2(rs.getInt("potential2"));
        equip.setPotential3(rs.getInt("potential3"));
        equip.setBonusPotential1(rs.getInt("bonusPotential1"));
        equip.setBonusPotential2(rs.getInt("bonusPotential2"));
        equip.setBonusPotential3(rs.getInt("bonusPotential3")); // 2026-11-25 D2 第6槽
        // 2026-11-25 197 独立品级字段：主/附加潜能 state（0=无，1..4/17..20）。
        equip.setPotState(rs.getInt("potState"));
        equip.setAddState(rs.getInt("addState"));
        // ⑦ 095 强化三件套：从 inventoryequipment 新增列装载（缺列时 DB 已 ALTER 补上）。
        equip.setSpark(rs.getInt("spark"));
        equip.setSoul(rs.getInt("soul"));
        equip.setStarForce(rs.getInt("starForce"));
        equip.setAnvilItemId(rs.getInt("anvilItemId"));
        // 197 武器突破值：V1.11.30 三列（DEFAULT 0，旧装备读出 0 即无突破属性）。
        equip.setLimitBreak(rs.getLong("limitBreak"));
        equip.setAddLimitPoint(rs.getLong("addLimitPoint"));
        equip.setAddLimitNum(rs.getInt("addLimitNum"));
        // 2026-12-02 符文装备实例级：从 inventoryequipment 4 列装载（V1.11.42，DEFAULT 0）。
        // 老装备列值为 0 ⇒ Equip 字段默认 0 语义一致；普通装备无符文 ⇒ 后续不触发任何加成/重算（零回归）。
        equip.setArcLevel(rs.getInt("arcLevel"));
        equip.setArcExp(rs.getInt("arcExp"));
        equip.setAutLevel(rs.getInt("autLevel"));
        equip.setAutExp(rs.getInt("autExp"));
        // 2026-11-25 缺口2：从 inventoryequipment 的 19 列装载火花（V1.11.35）。
        // DEFAULT 0 ⇒ 老装备读出零值容器，与 Equip 字段默认值语义一致。
        NirvanaFlame flame = new NirvanaFlame();
        flame.setNstr((short) rs.getInt("nstr"));
        flame.setNdex((short) rs.getInt("ndex"));
        flame.setNint((short) rs.getInt("nint"));
        flame.setNluk((short) rs.getInt("nluk"));
        flame.setNhp((short) rs.getInt("nhp"));
        flame.setNmp((short) rs.getInt("nmp"));
        flame.setNwatk((short) rs.getInt("nwatk"));
        flame.setNmatk((short) rs.getInt("nmatk"));
        flame.setNwdef((short) rs.getInt("nwdef"));
        flame.setNmdef((short) rs.getInt("nmdef"));
        flame.setNacc((short) rs.getInt("nacc"));
        flame.setNavoid((short) rs.getInt("navoid"));
        flame.setNhands((short) rs.getInt("nhands"));
        flame.setNspeed((short) rs.getInt("nspeed"));
        flame.setNjump((short) rs.getInt("njump"));
        flame.setNbossDamage((short) rs.getInt("nbossDamage"));
        flame.setNignorePDR((short) rs.getInt("nignorePDR"));
        flame.setNtotalDamage((short) rs.getInt("ntotalDamage"));
        flame.setNallStat((short) rs.getInt("nallStat"));
        equip.setNirvanaFlame(flame);
        equip.setExpiration(rs.getLong("expiration"));
        equip.setGiftFrom(rs.getString("giftFrom"));
        equip.setRingId(rs.getInt("ringid"));

        return equip;
    }

    /** 填充 {@link #INSERT_INVENTORY_EQUIPMENT} 的 61 个占位符（38 基础 + 4 符文列 + 19 火花列）。 */
    private static void setEquipInsertParams(PreparedStatement ps, int inventoryItemId, Equip equip) throws SQLException {
        ps.setInt(1, inventoryItemId);
        ps.setInt(2, equip.getUpgradeSlots());
        ps.setInt(3, equip.getLevel());
        ps.setInt(4, equip.getStr());
        ps.setInt(5, equip.getDex());
        ps.setInt(6, equip.getInt());
        ps.setInt(7, equip.getLuk());
        ps.setInt(8, equip.getHp());
        ps.setInt(9, equip.getMp());
        ps.setInt(10, equip.getWatk());
        ps.setInt(11, equip.getMatk());
        ps.setInt(12, equip.getWdef());
        ps.setInt(13, equip.getMdef());
        ps.setInt(14, equip.getAcc());
        ps.setInt(15, equip.getAvoid());
        ps.setInt(16, equip.getHands());
        ps.setInt(17, equip.getSpeed());
        ps.setInt(18, equip.getJump());
        ps.setInt(19, 0); // locked
        ps.setInt(20, equip.getVicious());
        ps.setInt(21, equip.getItemLevel());
        ps.setInt(22, equip.getItemExp());
        ps.setInt(23, equip.getRingId());
        ps.setInt(24, equip.getPotential1());
        ps.setInt(25, equip.getPotential2());
        ps.setInt(26, equip.getPotential3());
        ps.setInt(27, equip.getBonusPotential1());
        ps.setInt(28, equip.getBonusPotential2());
        ps.setInt(29, equip.getBonusPotential3()); // 2026-11-25 D2 第6槽
        ps.setInt(30, equip.getPotState());        // 2026-11-25 197 独立品级
        ps.setInt(31, equip.getAddState());
        ps.setInt(32, equip.getSpark());
        ps.setInt(33, equip.getSoul());
        ps.setInt(34, equip.getStarForce());
        ps.setInt(35, equip.getAnvilItemId());
        // 197 武器突破值三列（V1.11.30）。
        ps.setLong(36, equip.getLimitBreak());
        ps.setLong(37, equip.getAddLimitPoint());
        ps.setInt(38, equip.getAddLimitNum());
        // 2026-12-02 符文装备实例级 4 列落库（V1.11.42）；顺序与 INSERT 列清单、load 读取严格一致。
        ps.setInt(39, equip.getArcLevel());
        ps.setInt(40, equip.getArcExp());
        ps.setInt(41, equip.getAutLevel());
        ps.setInt(42, equip.getAutExp());
        // 2026-11-25 缺口2：19 维火花落库（V1.11.35）；NirvanaFlame 永不为 null（Equip 字段默认零值容器）。
        // 顺序与 INSERT 列顺序、NirvanaFlame.java:30-48 字段顺序三者严格一致（本轮因符文 4 列整体后移 4 位）。
        NirvanaFlame f = equip.getNirvanaFlame();
        ps.setInt(43, f.getNstr());
        ps.setInt(44, f.getNdex());
        ps.setInt(45, f.getNint());
        ps.setInt(46, f.getNluk());
        ps.setInt(47, f.getNhp());
        ps.setInt(48, f.getNmp());
        ps.setInt(49, f.getNwatk());
        ps.setInt(50, f.getNmatk());
        ps.setInt(51, f.getNwdef());
        ps.setInt(52, f.getNmdef());
        ps.setInt(53, f.getNacc());
        ps.setInt(54, f.getNavoid());
        ps.setInt(55, f.getNhands());
        ps.setInt(56, f.getNspeed());
        ps.setInt(57, f.getNjump());
        ps.setInt(58, f.getNbossDamage());
        ps.setInt(59, f.getNignorePDR());
        ps.setInt(60, f.getNtotalDamage());
        ps.setInt(61, f.getNallStat());
    }

    public static List<Pair<Item, Integer>> loadEquippedItems(int id, boolean isAccount, boolean login) throws SQLException {
        List<Pair<Item, Integer>> items = new ArrayList<>();

        StringBuilder query = new StringBuilder();
        query.append("SELECT * FROM ");
        query.append("(SELECT id, accountid FROM characters) AS accountterm ");
        query.append("RIGHT JOIN ");
        query.append("(SELECT * FROM (`inventoryitems` LEFT JOIN `inventoryequipment` USING(`inventoryitemid`))) AS equipterm");
        query.append(" ON accountterm.id=equipterm.characterid ");
        query.append("WHERE accountterm.`");
        query.append(isAccount ? "accountid" : "characterid");
        query.append("` = ?");
        query.append(login ? " AND `inventorytype` = " + InventoryType.EQUIPPED.getType() : "");

        try (Connection con = DatabaseConnection.getConnection()) {
            try (PreparedStatement ps = con.prepareStatement(query.toString())) {
                ps.setInt(1, id);

                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        Integer cid = rs.getInt("characterid");
                        items.add(new Pair<>(loadEquipFromResultSet(rs), cid));
                    }
                }
            }
        }

        return items;
    }

    private List<Pair<Item, InventoryType>> loadItemsCommon(int id, boolean login) throws SQLException {
        List<Pair<Item, InventoryType>> items = new ArrayList<>();

        try (Connection con = DatabaseConnection.getConnection()) {
            StringBuilder query = new StringBuilder();
            query.append("SELECT * FROM `inventoryitems` LEFT JOIN `inventoryequipment` USING(`inventoryitemid`) WHERE `type` = ? AND `");
            query.append(account ? "accountid" : "characterid").append("` = ?");

            if (login) {
                query.append(" AND `inventorytype` = ").append(InventoryType.EQUIPPED.getType());
            }

            try (PreparedStatement ps = con.prepareStatement(query.toString())) {
                ps.setInt(1, value);
                ps.setInt(2, id);

                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        InventoryType mit = InventoryType.getByType(rs.getByte("inventorytype"));

                        if (mit.equals(InventoryType.EQUIP) || mit.equals(InventoryType.EQUIPPED)) {
                            items.add(new Pair<>(loadEquipFromResultSet(rs), mit));
                        } else {
                            int petid = rs.getInt("petid");
                            if (rs.wasNull()) {
                                petid = -1;
                            }

                            Item item = new Item(rs.getInt("itemid"), (byte) rs.getInt("position"), (short) rs.getInt("quantity"), petid);
                            if ((this == STORAGE || this == MERCHANT) && petid > 0 && item.getPetId() != petid) {
                                throw new SQLException("Incomplete pet record in " + name());
                            }
                            item.setOwner(rs.getString("owner"));
                            item.setExpiration(rs.getLong("expiration"));
                            item.setGiftFrom(rs.getString("giftFrom"));
                            item.setFlag((short) rs.getInt("flag"));
                            items.add(new Pair<>(item, mit));
                        }
                    }
                }
            }
        }
        return items;
    }

    private void saveItemsCommon(List<Pair<Item, InventoryType>> items, int id, Connection con) throws SQLException {
        Lock lock = locks[id % lockCount];
        lock.lock();
        try {
            // 仅在调用方未开事务时自己管事务，避免 DELETE 已提交但 INSERT 失败导致物品丢失。
            // Character.saveCharToDB 已 setAutoCommit(false)，此处不接管；其他调用方
            // （如 HiredMerchant.saveItems）默认 autoCommit=true，此处包裹事务保证原子性。
            boolean ownTransaction = con.getAutoCommit();
            if (ownTransaction) {
                con.setAutoCommit(false);
            }
            try {
                StringBuilder query = new StringBuilder();
                query.append("DELETE `inventoryitems`, `inventoryequipment` FROM `inventoryitems` LEFT JOIN `inventoryequipment` USING(`inventoryitemid`) WHERE `type` = ? AND `");
                query.append(account ? "accountid" : "characterid").append("` = ?");

                try (PreparedStatement ps = con.prepareStatement(query.toString())) {
                    ps.setInt(1, value);
                    ps.setInt(2, id);
                    ps.executeUpdate();
                }

                try (PreparedStatement psItem = con.prepareStatement(INSERT_INVENTORY_ITEMS, Statement.RETURN_GENERATED_KEYS)) {
                    if (!items.isEmpty()) {
                        for (Pair<Item, InventoryType> pair : items) {
                            Item item = pair.getLeft();
                            InventoryType mit = pair.getRight();
                            psItem.setInt(1, value);
                            psItem.setString(2, account ? null : String.valueOf(id));
                            psItem.setString(3, account ? String.valueOf(id) : null);
                            psItem.setInt(4, item.getItemId());
                            psItem.setInt(5, mit.getType());
                            psItem.setInt(6, item.getPosition());
                            psItem.setInt(7, item.getQuantity());
                            psItem.setString(8, item.getOwner());
                            psItem.setInt(9, item.getPetId());      // thanks Daddy Egg for alerting a case of unique petid constraint breach getting raised
                            psItem.setInt(10, item.getFlag());
                            psItem.setLong(11, item.getExpiration());
                            psItem.setString(12, item.getGiftFrom());
                            psItem.executeUpdate();

                            if (mit.equals(InventoryType.EQUIP) || mit.equals(InventoryType.EQUIPPED)) {
                                try (PreparedStatement psEquip = con.prepareStatement(INSERT_INVENTORY_EQUIPMENT)) {
                                    try (ResultSet rs = psItem.getGeneratedKeys()) {
                                        if (!rs.next()) {
                                            throw new RuntimeException("Inserting item failed.");
                                        }

                                        setEquipInsertParams(psEquip, rs.getInt(1), (Equip) item);
                                    }
                                    psEquip.executeUpdate();
                                }
                            }
                        }
                    }
                }
                if (ownTransaction) {
                    con.commit();
                }
            } catch (SQLException | RuntimeException e) {
                if (ownTransaction) {
                    try {
                        con.rollback();
                    } catch (SQLException re) {
                        e.addSuppressed(re);
                    }
                }
                throw e;
            } finally {
                if (ownTransaction) {
                    try {
                        con.setAutoCommit(true);
                    } catch (SQLException se) {
                        // ignore restore failure
                    }
                }
            }
        } finally {
            lock.unlock();
        }
    }

    private List<Pair<Item, InventoryType>> loadItemsMerchant(int id, boolean login) throws SQLException {
        List<Pair<Item, InventoryType>> items = new ArrayList<>();

        try (Connection con = DatabaseConnection.getConnection()) {
            StringBuilder query = new StringBuilder();
            query.append("SELECT * FROM `inventoryitems` LEFT JOIN `inventoryequipment` USING(`inventoryitemid`) WHERE `type` = ? AND `");
            query.append(account ? "accountid" : "characterid").append("` = ?");

            if (login) {
                query.append(" AND `inventorytype` = ").append(InventoryType.EQUIPPED.getType());
            }

            try (PreparedStatement ps = con.prepareStatement(query.toString())) {
                ps.setInt(1, value);
                ps.setInt(2, id);

                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        short bundles = 0;
                        try (PreparedStatement psBundle = con.prepareStatement("SELECT `bundles` FROM `inventorymerchant` WHERE `inventoryitemid` = ?")) {
                            psBundle.setInt(1, rs.getInt("inventoryitemid"));

                            try (ResultSet rs2 = psBundle.executeQuery()) {
                                if (rs2.next()) {
                                    bundles = rs2.getShort("bundles");
                                }
                            }
                        }

                        InventoryType mit = InventoryType.getByType(rs.getByte("inventorytype"));

                        if (mit.equals(InventoryType.EQUIP) || mit.equals(InventoryType.EQUIPPED)) {
                            items.add(new Pair<>(loadEquipFromResultSet(rs), mit));
                        } else {
                            if (bundles > 0) {
                                int petid = rs.getInt("petid");
                                if (rs.wasNull()) {
                                    petid = -1;
                                }

                                Item item = new Item(rs.getInt("itemid"), (byte) rs.getInt("position"), (short) (bundles * rs.getInt("quantity")), petid);
                                item.setOwner(rs.getString("owner"));
                                item.setExpiration(rs.getLong("expiration"));
                                item.setGiftFrom(rs.getString("giftFrom"));
                                item.setFlag((short) rs.getInt("flag"));
                                items.add(new Pair<>(item, mit));
                            }
                        }
                    }
                }
            }
        }
        return items;
    }

    private void saveItemsMerchant(List<Pair<Item, InventoryType>> items, List<Short> bundlesList, int id, Connection con) throws SQLException {
        Lock lock = locks[id % lockCount];
        lock.lock();
        try {
            // 仅在调用方未开事务时自己管事务，避免 DELETE 已提交但 INSERT 失败导致物品丢失。
            // HiredMerchant.saveItems 默认 autoCommit=true，此处包裹事务保证
            // inventorymerchant + inventoryitems + inventoryequipment 的 DELETE/INSERT 原子提交。
            boolean ownTransaction = con.getAutoCommit();
            if (ownTransaction) {
                con.setAutoCommit(false);
            }
            try {
                try (PreparedStatement ps = con.prepareStatement("DELETE FROM `inventorymerchant` WHERE `characterid` = ?")) {
                    ps.setInt(1, id);
                    ps.executeUpdate();
                }

                StringBuilder query = new StringBuilder();
                query.append("DELETE `inventoryitems`, `inventoryequipment` FROM `inventoryitems` LEFT JOIN `inventoryequipment` USING(`inventoryitemid`) WHERE `type` = ? AND `");
                query.append(account ? "accountid" : "characterid").append("` = ?");

                try (PreparedStatement ps = con.prepareStatement(query.toString())) {
                    ps.setInt(1, value);
                    ps.setInt(2, id);
                    ps.executeUpdate();
                }

                int i = 0;
                for (Pair<Item, InventoryType> pair : items) {
                    final Item item = pair.getLeft();
                    final Short bundles = bundlesList.get(i);
                    final InventoryType mit = pair.getRight();
                    i++;

                    final int genKey;
                    // Item
                    try (PreparedStatement ps = con.prepareStatement(INSERT_INVENTORY_ITEMS, Statement.RETURN_GENERATED_KEYS)) {
                        ps.setInt(1, value);
                        ps.setString(2, account ? null : String.valueOf(id));
                        ps.setString(3, account ? String.valueOf(id) : null);
                        ps.setInt(4, item.getItemId());
                        ps.setInt(5, mit.getType());
                        ps.setInt(6, item.getPosition());
                        ps.setInt(7, item.getQuantity());
                        ps.setString(8, item.getOwner());
                        ps.setInt(9, item.getPetId());
                        ps.setInt(10, item.getFlag());
                        ps.setLong(11, item.getExpiration());
                        ps.setString(12, item.getGiftFrom());
                        ps.executeUpdate();

                        try (ResultSet rs = ps.getGeneratedKeys()) {
                            if (!rs.next()) {
                                throw new RuntimeException("Inserting item failed.");
                            }

                            genKey = rs.getInt(1);
                        }
                    }

                    // Merchant
                    try (PreparedStatement ps = con.prepareStatement("INSERT INTO `inventorymerchant` VALUES (DEFAULT, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
                        ps.setInt(1, genKey);
                        ps.setInt(2, id);
                        ps.setInt(3, bundles);
                        ps.executeUpdate();
                    }

                    // Equipment
                    if (mit.equals(InventoryType.EQUIP) || mit.equals(InventoryType.EQUIPPED)) {
                        try (PreparedStatement ps = con.prepareStatement(INSERT_INVENTORY_EQUIPMENT)) {
                            setEquipInsertParams(ps, genKey, (Equip) item);
                            ps.executeUpdate();
                        }
                    }
                }
                if (ownTransaction) {
                    con.commit();
                }
            } catch (SQLException | RuntimeException e) {
                if (ownTransaction) {
                    try {
                        con.rollback();
                    } catch (SQLException re) {
                        e.addSuppressed(re);
                    }
                }
                throw e;
            } finally {
                if (ownTransaction) {
                    try {
                        con.setAutoCommit(true);
                    } catch (SQLException se) {
                        // ignore restore failure
                    }
                }
            }
        } finally {
            lock.unlock();
        }
    }
}
