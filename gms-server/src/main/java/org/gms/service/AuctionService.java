package org.gms.service;

import org.gms.dao.JdbcStatements;
import org.gms.client.Character;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ItemMarket;
import org.gms.dao.entity.ItemStoreRow;
import org.gms.constants.inventory.ItemConstants;
import org.gms.server.ItemInformationProvider;
import org.gms.util.DatabaseConnection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * 拍卖行服务端数据层（197 TMS280 → s9 移植）。
 *
 * <p>职责：拍卖条目的内存数据结构 + 上架 / 下架 / 购买 / 搜索 / 领取的 DAO 逻辑。
 * DAO 风格沿用 s9 现有 {@code org.gms.util.DatabaseConnection + PreparedStatement}
 * （参考 CharacterService / EnterMTSHandler），未引入 MyBatis-Flex，便于独立编译。
 *
 * <p><b>诚实边界（务必先读）：</b>
 * <ol>
 *   <li>物品快照序列化目前只保存「基础字段」：itemid / quantity / position / flag /
 *       expiration / owner / giftFrom / petid，以及装备的核心属性 + 6 槽潜能 + 197 品级/
 *       强化字段。197 的怪怪卡(fskill..foption3)、剪刀次数(karmaCount)、染色(itemColorvar)、
 *       附加属性(nstr..nallStat)等字段已在 DDL 中保留占位列，但当前端 Item/Equip 没有对应
 *       Java 语义，故读写时恒为默认值 —— 属于<b>简化实现</b>，不是全量无损快照。</li>
 *   <li>不持久化 197 的「全服内存表 WorldAuction.items」；本实现直接以 DB 表为准，
 *       每次查询走 SQL，避免多频道内存不一致。性能低于 197 的内存表，但正确性优先。</li>
 *   <li> commission / 税率、保证金(ServerConfig.AUCTION_SHELF_MESO)、频道迁移、
 *       奖励下发(领取报酬/领取物品)等业务由 handler 层组织；本类只保证状态机与 DB 原子性。</li>
 *   <li>状态值直接沿用 197 type 原值：0=在售, 2=已买(待领), 4=下架(待领回),
 *       9=重新上架历史, 17/18/27/28=领取后的历史态, -1=售罄子条目(购买数量)。</li>
 * </ol>
 *
 * <p>表结构见 {@code db/migration/V1.11.29__auction.sql}。
 */
public final class AuctionService {
    private static final Logger log = LoggerFactory.getLogger(AuctionService.class);

    /** 在售（197 type=0）。 */
    public static final int STATUS_SELLING = 0;
    /** 已购买待领取（197 type=2）。 */
    public static final int STATUS_SOLD = 2;
    /** 下架待领回（197 type=4）。 */
    public static final int STATUS_TAKEN_DOWN = 4;
    /** 重新上架历史（197 type=9）。 */
    public static final int STATUS_RELIST_HISTORY = 9;
    /** 卖家已领报酬（197 type=18）。 */
    public static final int STATUS_REWARD_CLAIMED = 18;
    /** 数量购买产生的售罄子条目（197 type=-1）。 */
    public static final int STATUS_SOLD_OUT_CHILD = -1;

    private AuctionService() {
    }

    // ========================================================================
    // 数据结构
    // ========================================================================

    /** 拍卖条目 = 197 AuctionItemPackage 的 s9 精简版。金额全部 long。 */
    public static final class AuctionItem {
        private long inventoryItemId; // 对应 197 Item.getInventoryId() / addAuctionItemInfo 的 invId
        private int itemType;         // 1=装备 2=其他 3=宠物
        private int characterId;      // 卖家角色ID
        private int accountId;        // 卖家账号ID
        private int itemId;
        private int inventoryType;
        private int position;
        private int quantity;
        private String owner = "";
        private int petId = -1;
        private int flag;
        private long expiration = -1L;
        private String giftFrom = "";
        private int uniqueId = -1;
        private int equipOnlyId = -1;
        private int espos;
        private int extended = -1;
        private long bid;             // 成交报酬
        private long meso;            // 标价（单价）
        private long expiredDate = -1L;
        private boolean bargain;
        private String ownerName = "";
        private int buyer;
        private int buyerAccId;
        private String buyerName = "";
        private long buyTime;
        private long sellReceiveTime;
        private long buyReceiveTime;
        private long startTime;
        private int status;
        /** 装备快照；非装备为 null。 */
        private EquipSnapshot equip;
        private transient ItemStoreRow heldInstance;

        public long getInventoryItemId() { return inventoryItemId; }
        public void setInventoryItemId(long v) { this.inventoryItemId = v; }
        public int getItemType() { return itemType; }
        public void setItemType(int v) { this.itemType = v; }
        public int getCharacterId() { return characterId; }
        public void setCharacterId(int v) { this.characterId = v; }
        public int getAccountId() { return accountId; }
        public void setAccountId(int v) { this.accountId = v; }
        public int getItemId() { return itemId; }
        public void setItemId(int v) { this.itemId = v; }
        public int getInventoryType() { return inventoryType; }
        public void setInventoryType(int v) { this.inventoryType = v; }
        public int getPosition() { return position; }
        public void setPosition(int v) { this.position = v; }
        public int getQuantity() { return quantity; }
        public void setQuantity(int v) { this.quantity = v; }
        public String getOwner() { return owner; }
        public void setOwner(String v) { this.owner = v == null ? "" : v; }
        public int getPetId() { return petId; }
        public void setPetId(int v) { this.petId = v; }
        public int getFlag() { return flag; }
        public void setFlag(int v) { this.flag = v; }
        public long getExpiration() { return expiration; }
        public void setExpiration(long v) { this.expiration = v; }
        public String getGiftFrom() { return giftFrom; }
        public void setGiftFrom(String v) { this.giftFrom = v == null ? "" : v; }
        public int getUniqueId() { return uniqueId; }
        public void setUniqueId(int v) { this.uniqueId = v; }
        public int getEquipOnlyId() { return equipOnlyId; }
        public void setEquipOnlyId(int v) { this.equipOnlyId = v; }
        public int getEspos() { return espos; }
        public void setEspos(int v) { this.espos = v; }
        public int getExtended() { return extended; }
        public void setExtended(int v) { this.extended = v; }
        public long getBid() { return bid; }
        public void setBid(long v) { this.bid = v; }
        public long getMeso() { return meso; }
        public void setMeso(long v) { this.meso = v; }
        public long getExpiredDate() { return expiredDate; }
        public void setExpiredDate(long v) { this.expiredDate = v; }
        public boolean isBargain() { return bargain; }
        public void setBargain(boolean v) { this.bargain = v; }
        public String getOwnerName() { return ownerName; }
        public void setOwnerName(String v) { this.ownerName = v == null ? "" : v; }
        public int getBuyer() { return buyer; }
        public void setBuyer(int v) { this.buyer = v; }
        public int getBuyerAccId() { return buyerAccId; }
        public void setBuyerAccId(int v) { this.buyerAccId = v; }
        public String getBuyerName() { return buyerName; }
        public void setBuyerName(String v) { this.buyerName = v == null ? "" : v; }
        public long getBuyTime() { return buyTime; }
        public void setBuyTime(long v) { this.buyTime = v; }
        public long getSellReceiveTime() { return sellReceiveTime; }
        public void setSellReceiveTime(long v) { this.sellReceiveTime = v; }
        public long getBuyReceiveTime() { return buyReceiveTime; }
        public void setBuyReceiveTime(long v) { this.buyReceiveTime = v; }
        public long getStartTime() { return startTime; }
        public void setStartTime(long v) { this.startTime = v; }
        public int getStatus() { return status; }
        public void setStatus(int v) { this.status = v; }
        public EquipSnapshot getEquipSnapshot() { return equip; }
        public void setEquipSnapshot(EquipSnapshot v) { this.equip = v; }
    }

    /** 装备快照（字段子集，详见类注释的诚实边界）。 */
    public static final class EquipSnapshot {
        public int upgradeSlots, level, itemLevel;
        public int str, dex, inte, luk, hp, mp, watk, matk, wdef, mdef, acc, avoid, hands, speed, jump;
        public int vicious, flag;
        public long itemExp;
        public int potential1, potential2, potential3;
        public int bonusPotential1, bonusPotential2, bonusPotential3;
        public int potState, addState;
        public int ringId = -1;
        public int spark, soul, starForce, anvilItemId;
        // 197 武器突破值（方案 C）：拍卖寄存/购回须保真，否则突破属性会在拍卖后丢失。
        public long limitBreak, addLimitPoint;
        public int addLimitNum;
    }

    /** 购买结果（DB 层原子更新结果）。 */
    public static final class BuyResult {
        private final boolean ok;
        private final int code; // 0=成功；102=道具不存在；106=金币不足；109=不能买自己
        private final AuctionItem item;

        BuyResult(boolean ok, int code, AuctionItem item) {
            this.ok = ok;
            this.code = code;
            this.item = item;
        }
        public boolean isOk() { return ok; }
        public int getCode() { return code; }
        public AuctionItem getItem() { return item; }
    }

    // ========================================================================
    // 读取 / 查询
    // ========================================================================

    private static final String SELECT_COLUMNS =
            JdbcStatements.sql(AuctionService.class, "selectColumns");

    private static AuctionItem readItem(ResultSet rs) throws SQLException {
        AuctionItem a = new AuctionItem();
        a.setInventoryItemId(rs.getLong("inventoryitemid"));
        a.setItemType(rs.getInt("type"));
        a.setCharacterId(rs.getInt("characterid"));
        a.setAccountId(rs.getInt("accountid"));
        a.setItemId(rs.getInt("itemid"));
        a.setInventoryType(rs.getInt("inventorytype"));
        a.setPosition(rs.getInt("position"));
        a.setQuantity(rs.getInt("quantity"));
        a.setOwner(rs.getString("owner"));
        a.setPetId(rs.getInt("petid"));
        a.setFlag(rs.getInt("itemflag"));
        a.setExpiration(rs.getLong("expiration"));
        a.setGiftFrom(rs.getString("giftfrom"));
        a.setUniqueId(rs.getInt("uniqueid"));
        a.setEquipOnlyId(rs.getInt("equiponlyid"));
        a.setEspos(rs.getInt("espos"));
        a.setExtended(rs.getInt("extended"));
        a.setBid(rs.getLong("bid"));
        a.setMeso(rs.getLong("meso"));
        a.setExpiredDate(rs.getLong("expiredate"));
        a.setBargain(rs.getBoolean("bargain"));
        a.setOwnerName(rs.getString("ownername"));
        a.setBuyer(rs.getInt("buyer"));
        a.setBuyerAccId(rs.getInt("buyeraccid"));
        a.setBuyerName(rs.getString("buyername"));
        a.setBuyTime(rs.getLong("buytime"));
        a.setSellReceiveTime(rs.getLong("sellreceivetime"));
        a.setBuyReceiveTime(rs.getLong("buyreceivetime"));
        a.setStartTime(rs.getLong("starttime"));
        a.setStatus(rs.getInt("status"));
        // 装备附表由 LEFT JOIN 而来：upgradeslots 为 NULL 表示非装备。
        int upgrades = rs.getInt("upgradeslots");
        if (!rs.wasNull()) {
            EquipSnapshot e = new EquipSnapshot();
            e.upgradeSlots = upgrades;
            e.level = rs.getInt("elevel");
            e.str = rs.getInt("str");
            e.dex = rs.getInt("dex");
            e.inte = rs.getInt("einte");
            e.luk = rs.getInt("luk");
            e.hp = rs.getInt("hp");
            e.mp = rs.getInt("mp");
            e.watk = rs.getInt("watk");
            e.matk = rs.getInt("matk");
            e.wdef = rs.getInt("wdef");
            e.mdef = rs.getInt("mdef");
            e.acc = rs.getInt("acc");
            e.avoid = rs.getInt("avoid");
            e.hands = rs.getInt("hands");
            e.speed = rs.getInt("speed");
            e.jump = rs.getInt("jump");
            e.vicious = rs.getInt("vicious");
            e.flag = rs.getInt("eflag");
            e.itemExp = rs.getLong("itemexp");
            e.itemLevel = rs.getInt("itemlevel");
            e.potential1 = rs.getInt("potential1");
            e.potential2 = rs.getInt("potential2");
            e.potential3 = rs.getInt("potential3");
            e.bonusPotential1 = rs.getInt("bonuspotential1");
            e.bonusPotential2 = rs.getInt("bonuspotential2");
            e.bonusPotential3 = rs.getInt("bonuspotential3");
            e.potState = rs.getInt("potstate");
            e.addState = rs.getInt("addstate");
            e.ringId = rs.getInt("ringid");
            e.limitBreak = rs.getLong("limitBreak");
            e.addLimitPoint = rs.getLong("addLimitPoint");
            e.addLimitNum = rs.getInt("addLimitNum");
            e.spark = rs.getInt("spark");
            e.soul = rs.getInt("soul");
            e.starForce = rs.getInt("starforce");
            e.anvilItemId = rs.getInt("anvilitemid");
            a.setEquipSnapshot(e);
        }
        return a;
    }

    private static List<AuctionItem> query(String where, Object... args) {
        List<AuctionItem> result = new ArrayList<>();
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(SELECT_COLUMNS + where)) {
            for (int i = 0; i < args.length; i++) {
                ps.setObject(i + 1, args[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(readItem(rs));
                }
            }
        } catch (SQLException e) {
            log.warn("[拍卖] 查询失败 where={}: {}", where, e.toString());
        }
        return result;
    }

    /** 在售列表（197 WorldAuction.getItems()：status=0 且数量>0 且未过期）。 */
    public static List<AuctionItem> loadSelling() {
        refreshExpired();
        return query(JdbcStatements.sql(AuctionService.class, "loadSellingWhereAStatus"),
                STATUS_SELLING);
    }

    /** 行情列表（197 getQuotesItems()：已成交的历史）。 */
    public static List<AuctionItem> loadQuotes() {
        return query(JdbcStatements.sql(AuctionService.class, "loadQuotesWhereABuyer"));
    }

    /** 我的出售窗口（197 getSellItems()）。 */
    public static List<AuctionItem> loadSellingByAccount(int accId) {
        return query(JdbcStatements.sql(AuctionService.class, "loadSellingByAccountWhereABuyer"),
                STATUS_SELLING, accId);
    }

    /** 完成窗口（197 getCompleteItems()）。 */
    public static List<AuctionItem> loadComplete(int accId) {
        return query(JdbcStatements.sql(AuctionService.class, "loadCompleteWhereAAccountid"), accId, accId);
    }

    /** 按 invId 查单条（197 findByIid()）。 */
    public static AuctionItem findByInventoryId(long invId) {
        List<AuctionItem> list = query(JdbcStatements.sql(AuctionService.class, "findByInventoryIdWhereAInventoryitemid"), invId);
        if (list.isEmpty()) return null;
        AuctionItem item = list.get(0);
        if (item.getEquipSnapshot() != null) {
            try (Connection con = DatabaseConnection.getConnection()) {
                item.heldInstance = ItemMarket.AUCTION.find(con, invId, item.getItemId());
            } catch (SQLException invalid) {
                log.warn("Auction instance unavailable for listing {}", invId);
                return null;
            }
        }
        return item;
    }

    /** 卖家当前占用栏位数（197 getAuctionSolt()）。 */
    public static int countSellerSlots(int accId) {
        return query(JdbcStatements.sql(AuctionService.class, "countSellerSlotsWhereAAccountid"), accId).size()
             + query(JdbcStatements.sql(AuctionService.class, "countSellerSlotsWhereABuyeraccid"), accId).size();
    }

    /** 把已过期在售条目批量转为「下架待领回」，对齐 197 getItems() 内的惰性过期。 */
    public static void refreshExpired() {
        long now = System.currentTimeMillis();
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(
                     JdbcStatements.sql(AuctionService.class, "refreshExpiredUpdateAuctionitems"))) {
            ps.setInt(1, STATUS_TAKEN_DOWN);
            ps.setLong(2, now);
            ps.setLong(3, now);
            ps.setLong(4, now);
            ps.setInt(5, STATUS_SELLING);
            ps.setLong(6, now);
            ps.executeUpdate();
        } catch (SQLException e) {
            log.warn("[拍卖] 过期刷新失败: {}", e.toString());
        }
    }

    // ========================================================================
    // 写入：上架 / 下架 / 购买 / 领取 / 搜索
    // ========================================================================

    /**
     * 上架（197 上架道具 case）。把一个 Item 快照写入 DB，返回带生成 invId 的条目。
     * 调用方（handler）负责：校验保证金、栏位、从玩家背包扣除道具。
     */
    public static AuctionItem list(Character chr, Item item, int quantity, long meso,
                                   long expiredDate, boolean bargain) {
        AuctionItem a = new AuctionItem();
        InventoryType invType = ItemConstants.getInventoryType(item.getItemId());
        a.setItemType(invType == null ? 2 : invType.getType());
        a.setCharacterId(chr.getId());
        a.setAccountId(chr.getAccountId());
        a.setItemId(item.getItemId());
        a.setInventoryType(invType == null ? 2 : invType.getType());
        a.setPosition(item.getPosition());
        a.setQuantity(quantity);
        a.setOwner(item.getOwner());
        a.setPetId(item.getPetId());
        a.setFlag(item.getFlag());
        a.setExpiration(item.getExpiration());
        a.setGiftFrom(item.getGiftFrom());
        a.setUniqueId(item.getCashId());
        a.setMeso(meso);
        a.setExpiredDate(expiredDate);
        a.setBargain(bargain);
        a.setOwnerName(chr.getName());
        a.setStartTime(System.currentTimeMillis());
        a.setStatus(STATUS_SELLING);
        if (item instanceof Equip) {
            a.setEquipSnapshot(captureEquip((Equip) item));
        }
        insert(a, item);
        return a;
    }

    /** 下架（197 下架道具 case）：仅允许卖家账号、状态必须在售。 */
    public static boolean takeDown(long invId, int accId) {
        AuctionItem a = findByInventoryId(invId);
        if (a == null || a.getAccountId() != accId || a.getStatus() != STATUS_SELLING) {
            return false;
        }
        long now = System.currentTimeMillis();
        return updateStatus(a, STATUS_TAKEN_DOWN, now, now, now, 0L);
    }

    /**
     * 购买（197 购买道具 case）。DB 层用单条条件 UPDATE 保证并发下不会超卖；
     * 金币扣除由 handler 在调用前后用 Character.gainMeso 完成（Character 不在本层事务内）。
     */
    public static BuyResult buy(long invId, long payMeso, Character buyer) {
        AuctionItem a = findByInventoryId(invId);
        if (a == null) {
            return new BuyResult(false, 102, null); // 道具不存在
        }
        if (a.getStatus() == STATUS_SOLD || a.getStatus() == STATUS_TAKEN_DOWN
                || a.getStatus() == STATUS_SOLD_OUT_CHILD
                || (a.getExpiredDate() > 0 && System.currentTimeMillis() > a.getExpiredDate())) {
            return new BuyResult(false, 102, a);
        }
        if (payMeso < a.getMeso()) {
            return new BuyResult(false, 106, a); // 金币不足
        }
        if (a.getAccountId() == buyer.getAccountId()) {
            return new BuyResult(false, 109, a); // 不能购买自己账号下的角色
        }
        long now = System.currentTimeMillis();
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(
                     JdbcStatements.sql(AuctionService.class, "buyUpdateAuctionitems"))) {
            ps.setInt(1, STATUS_SOLD);
            ps.setLong(2, payMeso);
            ps.setInt(3, buyer.getId());
            ps.setInt(4, buyer.getAccountId());
            ps.setString(5, buyer.getName());
            ps.setLong(6, now);
            ps.setLong(7, now);
            ps.setLong(8, now);
            ps.setLong(9, invId);
            ps.setInt(10, STATUS_SELLING);
            if (ps.executeUpdate() != 1) {
                return new BuyResult(false, 102, a); // 并发下已被他人买走
            }
        } catch (SQLException e) {
            log.warn("[拍卖] 购买更新失败 invId={}: {}", invId, e.toString());
            return new BuyResult(false, 102, a);
        }
        return new BuyResult(true, 0, findByInventoryId(invId));
    }

    /**
     * 重新上架（197 AuctionHandler:148-152，纠错见 DEEP-AUDIT-ANSWER.md:16）：
     * 原 TODO 注释写反「旧9新0」，197 实证为「旧条目 status 4→0 复活在售 + 新插一条 type9 历史快照」。
     * 单连接事务（setAutoCommit(false)）：UPDATE 旧条目复活 + INSERT 历史快照（含装备附表），
     * 任一步失败整体回滚。保证金由 handler 层扣除（不在本数据层事务内，与 buy/list 同口径）。
     *
     * @return true=事务提交成功；false=条目不存在/非下架态/DB 异常（已回滚）
     */
    public static boolean relist(long invId, int accId) {
        // 先读快照（只读连接，与写事务分开）：校验归属与状态，并拿到完整字段做历史副本。
        AuctionItem a = findByInventoryId(invId);
        if (a == null || a.getAccountId() != accId || a.getStatus() != STATUS_TAKEN_DOWN) {
            return false;
        }
        Connection con = null;
        boolean prevAutoCommit = true;
        try {
            con = DatabaseConnection.getConnection();
            prevAutoCommit = con.getAutoCommit();
            con.setAutoCommit(false); // 单连接事务：复活 + 历史快照原子完成

            // ① 旧条目复活：4 → 0，清掉领取时间戳，重置 startTime 为当前时刻。
            long now = System.currentTimeMillis();
            try (PreparedStatement ps = con.prepareStatement(
                    JdbcStatements.sql(AuctionService.class, "relistUpdateAuctionitems"))) {
                ps.setInt(1, STATUS_SELLING);
                ps.setLong(2, now);
                ps.setLong(3, 0L);
                ps.setLong(4, 0L);
                ps.setLong(5, invId);
                ps.setInt(6, accId);
                ps.setInt(7, STATUS_TAKEN_DOWN);
                if (ps.executeUpdate() != 1) {
                    con.rollback(); // 条件未命中：并发下状态已变，整笔回滚
                    log.warn("[拍卖] 重新上架复活失败 invId={}（状态并发变化）", invId);
                    return false;
                }
            }

            // ② 新插 type9 历史快照：itemType 记 9（197 type 语义），status 记 9，
            //    复制旧条目的物品/金额/卖家全部字段，作为重新上架的历史留痕。
            insertRelistHistory(con, a, now);
            con.commit();
            log.info("[拍卖日志] 重新上架事务提交 invId={} itemId={} accId={}", invId, a.getItemId(), accId);
            return true;
        } catch (SQLException e) {
            if (con != null) {
                try { con.rollback(); } catch (SQLException ignore) { /* 回滚失败不覆盖原异常 */ }
            }
            log.warn("[拍卖] 重新上架事务失败 invId={}: {}", invId, e.toString());
            return false;
        } finally {
            if (con != null) {
                try { con.setAutoCommit(prevAutoCommit); } catch (SQLException ignore) { /* 恢复连接默认态 */ }
            }
        }
    }

    /**
     * 数量购买（197 AuctionHandler:273-280，纠错见 DEEP-AUDIT-ANSWER.md:17）：
     * 原 TODO 注释写反「子条目 type=-1」，197 实证为「原条目按 count 减量（减到 0 才置 -1 售罄）
     * + 新插一条 type2 子条目给买家」。payMeso 在此处是「单价」，总额 = 单价 × count 由 handler 结算。
     * 单连接事务（setAutoCommit(false)）：条件减量 + 插入买家子条目原子完成；
     * 条件 UPDATE（status=0 且 quantity>=count）保证并发下不超卖，沿用 buy():452-454 的
     * executeUpdate()!=1 判定。
     *
     * @return BuyResult：成功 ok=true；失败 code=102（不存在/已售罄/并发超卖）
     */
    public static BuyResult buyCount(long invId, int count, long payMeso, Character buyer) {
        AuctionItem a = findByInventoryId(invId);
        if (a == null || (a.getExpiredDate() > 0 && System.currentTimeMillis() > a.getExpiredDate())) {
            return new BuyResult(false, 102, null);
        }
        if (a.getStatus() != STATUS_SELLING || a.getQuantity() < count) {
            return new BuyResult(false, 102, a); // 非在售或库存不足
        }
        if (a.getAccountId() == buyer.getAccountId()) {
            return new BuyResult(false, 109, a); // 不能购买自己账号下的角色
        }
        Connection con = null;
        boolean prevAutoCommit = true;
        long now = System.currentTimeMillis();
        try {
            con = DatabaseConnection.getConnection();
            prevAutoCommit = con.getAutoCommit();
            con.setAutoCommit(false); // 单连接事务：减量 + 子条目原子完成

            // ① 条件减量：仅当仍在售且库存 >= count 才命中；减到 0 置 -1 售罄态。
            int remain = a.getQuantity() - count;
            int nextStatus = remain <= 0 ? STATUS_SOLD_OUT_CHILD : STATUS_SELLING;
            try (PreparedStatement ps = con.prepareStatement(
                    JdbcStatements.sql(AuctionService.class, "buyCountUpdateAuctionitems"))) {
                ps.setInt(1, remain <= 0 ? 0 : remain);
                ps.setInt(2, nextStatus);
                ps.setLong(3, invId);
                ps.setInt(4, STATUS_SELLING);
                ps.setInt(5, count);
                if (ps.executeUpdate() != 1) {
                    con.rollback(); // 并发下库存已被他人扣减，整笔回滚（防超卖）
                    log.warn("[拍卖] 数量购买减量失败 invId={} count={}（并发超卖）", invId, count);
                    return new BuyResult(false, 102, a);
                }
            }

            // ② 新插 type2 子条目给买家：复制物品快照 + 买家信息 + bid=单价×count。
            //    status 用 STATUS_SOLD(2)，buyer/buyeraccid/buyername 记买家，作为其「待领取物品」。
            insertBuyCountChild(con, a, count, payMeso, buyer, now);
            con.commit();
            log.info("[拍卖日志] 数量购买事务提交 invId={} itemId={} x{} 买家={}",
                    invId, a.getItemId(), count, buyer.getName());
            return new BuyResult(true, 0, findByInventoryId(invId));
        } catch (SQLException e) {
            if (con != null) {
                try { con.rollback(); } catch (SQLException ignore) { /* 回滚失败不覆盖原异常 */ }
            }
            log.warn("[拍卖] 数量购买事务失败 invId={}: {}", invId, e.toString());
            return new BuyResult(false, 102, a);
        } finally {
            if (con != null) {
                try { con.setAutoCommit(prevAutoCommit); } catch (SQLException ignore) { /* 恢复连接默认态 */ }
            }
        }
    }

    /**
     * 在重新上架事务内插入 type9 历史快照。字段复制自源条目（itemType 记 9 而非原值，
     * 197 用 type 字段区分历史快照）。装备附表一并复制，保证历史可追溯。
     */
    private static void insertRelistHistory(Connection con, AuctionItem a, long now) throws SQLException {
        String sql = JdbcStatements.sql(AuctionService.class, "insertRelistHistoryInsertAuctionitems");
        try (PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, STATUS_RELIST_HISTORY); // type=9 历史快照
            ps.setInt(2, a.getCharacterId());
            ps.setInt(3, a.getAccountId());
            ps.setInt(4, a.getItemId());
            ps.setInt(5, a.getInventoryType());
            ps.setInt(6, a.getPosition());
            ps.setInt(7, a.getQuantity());
            ps.setString(8, a.getOwner());
            ps.setString(9, "");
            ps.setInt(10, a.getPetId());
            ps.setInt(11, a.getFlag());
            ps.setLong(12, a.getExpiration());
            ps.setString(13, a.getGiftFrom());
            ps.setInt(14, a.getUniqueId());
            ps.setInt(15, a.getEquipOnlyId());
            ps.setInt(16, a.getEspos());
            ps.setInt(17, a.getExtended());
            ps.setLong(18, a.getBid());
            ps.setLong(19, a.getMeso());
            ps.setLong(20, a.getExpiredDate());
            ps.setBoolean(21, a.isBargain());
            ps.setString(22, a.getOwnerName());
            ps.setInt(23, a.getBuyer());
            ps.setInt(24, a.getBuyerAccId());
            ps.setString(25, a.getBuyerName());
            ps.setLong(26, a.getBuyTime());
            ps.setLong(27, now);
            ps.setLong(28, now);
            ps.setLong(29, now);
            ps.setInt(30, STATUS_RELIST_HISTORY); // status 也记 9，与 loadComplete 的 IN(2,4,9,...) 对齐
            ps.executeUpdate();
            long generatedId = -1L;
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    generatedId = rs.getLong(1);
                }
            }
            if (generatedId > 0 && a.getEquipSnapshot() != null) {
                insertEquip(con, generatedId, a.getEquipSnapshot()); // 装备附表随历史快照复制
            }
        }
    }

    /**
     * 在数量购买事务内插入 type2 买家子条目（待领取）。物品快照复制自源条目，
     * quantity 为本次购买数量，status=STATUS_SOLD(2)，buyer 记买家；bid=单价×count。
     * 装备附表一并复制，保证买家领取物品时属性不丢。
     */
    private static void insertBuyCountChild(Connection con, AuctionItem a, int count, long payMeso,
                                            Character buyer, long now) throws SQLException {
        String sql = JdbcStatements.sql(AuctionService.class, "insertRelistHistoryInsertAuctionitems");
        try (PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, STATUS_SOLD); // type=2 已购子条目（197 纠错：不是 -1）
            ps.setInt(2, a.getCharacterId());
            ps.setInt(3, a.getAccountId()); // 卖家账号保留在 accountid，便于卖家领报酬
            ps.setInt(4, a.getItemId());
            ps.setInt(5, a.getInventoryType());
            ps.setInt(6, a.getPosition());
            ps.setInt(7, count); // 本次购买数量
            ps.setString(8, a.getOwner());
            ps.setString(9, "");
            ps.setInt(10, a.getPetId());
            ps.setInt(11, a.getFlag());
            ps.setLong(12, a.getExpiration());
            ps.setString(13, a.getGiftFrom());
            ps.setInt(14, a.getUniqueId());
            ps.setInt(15, a.getEquipOnlyId());
            ps.setInt(16, a.getEspos());
            ps.setInt(17, a.getExtended());
            ps.setLong(18, payMeso * count); // bid=成交总额，卖家领报酬按此计算
            ps.setLong(19, a.getMeso());
            ps.setLong(20, a.getExpiredDate());
            ps.setBoolean(21, a.isBargain());
            ps.setString(22, a.getOwnerName());
            ps.setInt(23, buyer.getId());       // buyer 记买家角色
            ps.setInt(24, buyer.getAccountId()); // buyeraccid 记买家账号
            ps.setString(25, buyer.getName());
            ps.setLong(26, now);
            ps.setLong(27, now);
            ps.setLong(28, now);
            ps.setLong(29, now);
            ps.setInt(30, STATUS_SOLD); // status=2 待领取
            ps.executeUpdate();
            long generatedId = -1L;
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    generatedId = rs.getLong(1);
                }
            }
            if (generatedId > 0 && a.getEquipSnapshot() != null) {
                insertEquip(con, generatedId, a.getEquipSnapshot()); // 装备附表随子条目复制
            }
        }
    }

    /** 领取报酬（197 领取报酬 case）：status 2/17 → 18/28。 */
    public static boolean claimReward(long invId, int accId) {
        AuctionItem a = findByInventoryId(invId);
        if (a == null || a.getAccountId() != accId) {
            return false;
        }
        int status = a.getStatus();
        if (status != STATUS_SOLD && status != 17) {
            return false;
        }
        return updateStatus(a, status == 17 ? 28 : STATUS_REWARD_CLAIMED,
                0L, System.currentTimeMillis(), 0L, a.getBid());
    }

    /** 领取物品（197 领取物品 case）：2/18 → 27/17；4 → 9。 */
    public static boolean claimItem(long invId, int accId) {
        AuctionItem a = findByInventoryId(invId);
        if (a == null) {
            return false;
        }
        boolean seller = a.getAccountId() == accId;
        boolean buyer = a.getBuyerAccId() == accId && a.getBuyer() > 0;
        int next;
        if (seller && a.getStatus() == STATUS_TAKEN_DOWN) {
            next = STATUS_RELIST_HISTORY; // 9
        } else if (buyer && a.getStatus() == STATUS_SOLD) {
            next = 17;
        } else if (buyer && a.getStatus() == STATUS_REWARD_CLAIMED) {
            next = 27;
        } else {
            return false;
        }
        return updateStatus(a, next, 0L, 0L, System.currentTimeMillis(), a.getBid());
    }

    /** 更新状态 + 三个时间戳 + bid，返回是否命中一行。 */
    private static boolean updateStatus(AuctionItem a, int status, long buyTime,
                                        long sellReceiveTime, long buyReceiveTime, long bid) {
        try (Connection con = DatabaseConnection.getConnection();
             PreparedStatement ps = con.prepareStatement(
                     JdbcStatements.sql(AuctionService.class, "updateStatusUpdateAuctionitems"))) {
            if (buyTime > 0) {
                ps.setLong(1, buyTime);
            } else {
                ps.setLong(1, a.getBuyTime());
            }
            ps.setLong(2, sellReceiveTime > 0 ? sellReceiveTime : a.getSellReceiveTime());
            ps.setLong(3, buyReceiveTime > 0 ? buyReceiveTime : a.getBuyReceiveTime());
            ps.setLong(4, bid);
            ps.setInt(5, status);
            ps.setLong(6, a.getInventoryItemId());
            return ps.executeUpdate() == 1;
        } catch (SQLException e) {
            log.warn("[拍卖] 更新状态失败 invId={}: {}", a.getInventoryItemId(), e.toString());
            return false;
        }
    }

    /**
     * 搜索（197 首页搜索 / 行情搜索）：按道具名包含 str1 或 str2，最多 100 条。
     * 名称来自 s9 ItemInformationProvider.getName()，与 197 ii.getName() 等价。
     */
    public static List<AuctionItem> search(List<AuctionItem> src, String str1, String str2) {
        List<AuctionItem> out = new ArrayList<>();
        if (src == null) {
            return out;
        }
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        for (AuctionItem a : src) {
            String name = ii.getName(a.getItemId());
            if (name == null) {
                name = "";
            }
            if ((!str1.isEmpty() && name.contains(str1)) || (!str2.isEmpty() && name.contains(str2))) {
                out.add(a);
                if (out.size() >= 100) {
                    break;
                }
            }
        }
        return out;
    }

    // ========================================================================
    // 快照序列化 / 反序列化（基础字段，见类注释诚实边界）
    // ========================================================================

    private static EquipSnapshot captureEquip(Equip e) {
        EquipSnapshot s = new EquipSnapshot();
        s.upgradeSlots = e.getUpgradeSlots();
        s.level = e.getLevel();
        s.itemLevel = e.getItemLevel();
        s.str = e.getStr();
        s.dex = e.getDex();
        s.inte = e.getInt();
        s.luk = e.getLuk();
        s.hp = e.getHp();
        s.mp = e.getMp();
        s.watk = e.getWatk();
        s.matk = e.getMatk();
        s.wdef = e.getWdef();
        s.mdef = e.getMdef();
        s.acc = e.getAcc();
        s.avoid = e.getAvoid();
        s.hands = e.getHands();
        s.speed = e.getSpeed();
        s.jump = e.getJump();
        s.vicious = e.getVicious();
        s.flag = e.getFlag();
        s.itemExp = e.getItemExp();
        s.potential1 = e.getPotential1();
        s.potential2 = e.getPotential2();
        s.potential3 = e.getPotential3();
        s.bonusPotential1 = e.getBonusPotential1();
        s.bonusPotential2 = e.getBonusPotential2();
        s.bonusPotential3 = e.getBonusPotential3();
        s.potState = e.getPotState();
        s.addState = e.getAddState();
        s.ringId = e.getRingId();
        s.limitBreak = e.getLimitBreak();
        s.addLimitPoint = e.getAddLimitPoint();
        s.addLimitNum = e.getAddLimitNum();
        s.spark = e.getSpark();
        s.soul = e.getSoul();
        s.starForce = e.getStarForce();
        s.anvilItemId = e.getAnvilItemId();
        return s;
    }

    /** 把 DB 快照还原为 s9 Item / Equip（供「领取物品」发还给玩家）。 */
    public static Item restoreItem(AuctionItem a) {
        Item item;
        EquipSnapshot e = a.getEquipSnapshot();
        if (e != null) {
            Equip equip = new Equip(a.getItemId(), (short) a.getPosition());
            equip.setUpgradeSlots((byte) e.upgradeSlots);
            equip.setLevel((byte) e.level);
            equip.setItemLevel((byte) e.itemLevel);
            equip.setStr((short) e.str);
            equip.setDex((short) e.dex);
            equip.setInt((short) e.inte);
            equip.setLuk((short) e.luk);
            equip.setHp((short) e.hp);
            equip.setMp((short) e.mp);
            equip.setWatk((short) e.watk);
            equip.setMatk((short) e.matk);
            equip.setWdef((short) e.wdef);
            equip.setMdef((short) e.mdef);
            equip.setAcc((short) e.acc);
            equip.setAvoid((short) e.avoid);
            equip.setHands((short) e.hands);
            equip.setSpeed((short) e.speed);
            equip.setJump((short) e.jump);
            equip.setVicious((short) e.vicious);
            equip.setItemExp((int) e.itemExp);
            equip.setPotential1(e.potential1);
            equip.setPotential2(e.potential2);
            equip.setPotential3(e.potential3);
            equip.setBonusPotential1(e.bonusPotential1);
            equip.setBonusPotential2(e.bonusPotential2);
            equip.setBonusPotential3(e.bonusPotential3);
            equip.setPotState(e.potState);
            equip.setAddState(e.addState);
            equip.setRingId(e.ringId);
            equip.setLimitBreak(e.limitBreak);
            equip.setAddLimitPoint(e.addLimitPoint);
            equip.setAddLimitNum(e.addLimitNum);
            equip.setSpark(e.spark);
            equip.setSoul(e.soul);
            equip.setStarForce(e.starForce);
            equip.setAnvilItemId(e.anvilItemId);
            ItemMarket.AUCTION.restore(equip, a.heldInstance);
            item = equip;
        } else if (a.getPetId() > -1) {
            item = new Item(a.getItemId(), (short) a.getPosition(), (short) a.getQuantity(), a.getPetId());
        } else {
            item = new Item(a.getItemId(), (short) a.getPosition(), (short) a.getQuantity());
        }
        item.setQuantity((short) a.getQuantity());
        item.setOwner(a.getOwner());
        item.setFlag((short) a.getFlag());
        item.setExpiration(a.getExpiration());
        item.setGiftFrom(a.getGiftFrom());
        return item;
    }

    private static void insert(AuctionItem a, Item source) {
        try (Connection con = DatabaseConnection.getConnection()) {
            con.setAutoCommit(false);
            try {
                insert(con, a);
                if (source instanceof Equip) {
                    ItemMarket.AUCTION.hold(con, a.getInventoryItemId(), a.getCharacterId(), source);
                }
                con.commit();
            } catch (SQLException | RuntimeException | Error failure) {
                con.rollback();
                throw failure;
            }
        } catch (SQLException failure) {
            a.setInventoryItemId(-1);
            log.warn("Auction listing failed for template {}", a.getItemId());
        }
    }

    private static void insert(Connection con, AuctionItem a) throws SQLException {
        String sql = JdbcStatements.sql(AuctionService.class, "insertRelistHistoryInsertAuctionitems");
        try (PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, a.getItemType());
            ps.setInt(2, a.getCharacterId());
            ps.setInt(3, a.getAccountId());
            ps.setInt(4, a.getItemId());
            ps.setInt(5, a.getInventoryType());
            ps.setInt(6, a.getPosition());
            ps.setInt(7, a.getQuantity());
            ps.setString(8, a.getOwner());
            ps.setString(9, "");
            ps.setInt(10, a.getPetId());
            ps.setInt(11, a.getFlag());
            ps.setLong(12, a.getExpiration());
            ps.setString(13, a.getGiftFrom());
            ps.setInt(14, a.getUniqueId());
            ps.setInt(15, a.getEquipOnlyId());
            ps.setInt(16, a.getEspos());
            ps.setInt(17, a.getExtended());
            ps.setLong(18, a.getBid());
            ps.setLong(19, a.getMeso());
            ps.setLong(20, a.getExpiredDate());
            ps.setBoolean(21, a.isBargain());
            ps.setString(22, a.getOwnerName());
            ps.setInt(23, a.getBuyer());
            ps.setInt(24, a.getBuyerAccId());
            ps.setString(25, a.getBuyerName());
            ps.setLong(26, a.getBuyTime());
            ps.setLong(27, a.getSellReceiveTime());
            ps.setLong(28, a.getBuyReceiveTime());
            ps.setLong(29, a.getStartTime());
            ps.setInt(30, a.getStatus());
            ps.executeUpdate();
            long generatedId = -1L;
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    generatedId = rs.getLong(1);
                }
            }
            a.setInventoryItemId(generatedId);
            if (a.getEquipSnapshot() != null) {
                insertEquip(con, generatedId, a.getEquipSnapshot());
            }
        }
    }

    private static void insertEquip(Connection con, long invId, EquipSnapshot e) throws SQLException {
        String sql = JdbcStatements.sql(AuctionService.class, "insertEquipInsertAuctionequipment");
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setLong(1, invId);
            ps.setInt(2, e.upgradeSlots);
            ps.setInt(3, e.level);
            ps.setInt(4, e.str);
            ps.setInt(5, e.dex);
            ps.setInt(6, e.inte);
            ps.setInt(7, e.luk);
            ps.setInt(8, e.hp);
            ps.setInt(9, e.mp);
            ps.setInt(10, e.watk);
            ps.setInt(11, e.matk);
            ps.setInt(12, e.wdef);
            ps.setInt(13, e.mdef);
            ps.setInt(14, e.acc);
            ps.setInt(15, e.avoid);
            ps.setInt(16, e.hands);
            ps.setInt(17, e.speed);
            ps.setInt(18, e.jump);
            ps.setInt(19, e.vicious);
            ps.setLong(20, e.itemExp);
            ps.setInt(21, e.itemLevel);
            ps.setInt(22, e.flag);
            ps.setInt(23, e.potential1);
            ps.setInt(24, e.potential2);
            ps.setInt(25, e.potential3);
            ps.setInt(26, e.bonusPotential1);
            ps.setInt(27, e.bonusPotential2);
            ps.setInt(28, e.bonusPotential3);
            ps.setInt(29, e.potState);
            ps.setInt(30, e.addState);
            ps.setInt(31, e.ringId);
            ps.setLong(32, e.limitBreak);
            ps.setLong(33, e.addLimitPoint);
            ps.setInt(34, e.addLimitNum);
            ps.setInt(35, e.spark);
            ps.setInt(36, e.soul);
            ps.setInt(37, e.starForce);
            ps.setInt(38, e.anvilItemId);
            ps.executeUpdate();
        }
    }
}
