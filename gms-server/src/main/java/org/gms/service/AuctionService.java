package org.gms.service;

import org.gms.dao.model.GeneratedId;
import org.gms.dao.model.StoreRow;
import org.gms.service.persistence.AuctionDataService;

import org.gms.client.Character;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.FlameTrade;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.TradeOffer;
import org.gms.client.inventory.manipulator.DropCapacity;
import org.gms.client.inventory.manipulator.KarmaManipulator;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ItemMarket;
import org.gms.dao.entity.ItemStoreRow;
import org.gms.constants.inventory.ItemConstants;
import org.gms.server.ItemInformationProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** 拍卖状态使用本服旧状态值，结算参考 TMS282 AuctionHouseHandler。
 * 同一事务中处理拍卖、背包与钱包，退还的保证金以原始上架实付为准。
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
        private String metadata = "";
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

    private static AuctionItem readItem(StoreRow rs) throws SQLException {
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
        a.metadata = rs.getString("gmlog");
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
        if (rs.getObject("upgradeslots") != null) {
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

    @FunctionalInterface
    private interface ListingQuery {
        List<StoreRow> fetch(AuctionDataService store) throws SQLException;
    }

    private static List<AuctionItem> query(ListingQuery load) {
        List<AuctionItem> result = new ArrayList<>();
        try (var store = AuctionDataService.open()) {
            for (StoreRow row : load.fetch(store)) result.add(readItem(row));
        } catch (SQLException e) {
            log.warn("[拍卖] 查询失败: {}", e.toString());
        }
        return result;
    }

    /** 在售列表（197 WorldAuction.getItems()：status=0 且数量>0 且未过期）。 */
    public static List<AuctionItem> loadSelling() {
        refreshExpired();
        return query(store -> store.loadSellingWhereAStatus(STATUS_SELLING));
    }

    /** 行情列表（197 getQuotesItems()：已成交的历史）。 */
    public static List<AuctionItem> loadQuotes() {
        return query(store -> store.loadQuotesWhereABuyer());
    }

    /** 我的出售窗口（197 getSellItems()）。 */
    public static List<AuctionItem> loadSellingByAccount(int accId) {
        refreshExpired();
        return query(store -> store.loadSellingByAccountWhereABuyer(STATUS_SELLING, accId));
    }

    /** 完成窗口（197 getCompleteItems()）。 */
    public static List<AuctionItem> loadComplete(int accId) {
        refreshExpired();
        return query(store -> store.loadCompleteWhereAAccountid(accId, accId));
    }

    /** 按 invId 查单条（197 findByIid()）。 */
    public static AuctionItem findByInventoryId(long invId) {
        List<AuctionItem> list = query(store -> store.findByInventoryIdWhereAInventoryitemid(invId));
        if (list.isEmpty()) return null;
        AuctionItem item = list.get(0);
        if (item.getEquipSnapshot() != null) {
            try (var store = AuctionDataService.open()) {
                item.heldInstance = ItemMarket.AUCTION.find(store.connection(), invId, item.getItemId());
            } catch (SQLException invalid) {
                log.warn("Auction instance unavailable for listing {}", invId);
                return null;
            }
        }
        return item;
    }

    /** 卖家当前占用栏位数（197 getAuctionSolt()）。 */
    public static int countSellerSlots(int accId) {
        return query(store -> store.countSellerSlotsWhereAAccountid(accId)).size()
             + query(store -> store.countSellerSlotsWhereABuyeraccid(accId)).size();
    }

    /** 把已过期在售条目批量转为「下架待领回」，对齐 197 getItems() 内的惰性过期。 */
    public static void refreshExpired() {
        long now = System.currentTimeMillis();
        try (var store = AuctionDataService.open()) {
            store.refreshExpiredUpdateAuctionitems(STATUS_TAKEN_DOWN, now, now, now, STATUS_SELLING, now, now);
        } catch (SQLException e) {
            log.warn("[拍卖] 过期刷新失败: {}", e.toString());
        }
    }

    // ========================================================================
    // 写入：上架 / 下架 / 购买 / 领取 / 搜索
    // ========================================================================

    static final long MIN_PRICE = 1_000L, MAX_PRICE = 999_999_999_999L;
    static final long DAY = 86_400_000L;

    static boolean priceAllowed(long unit, int count) {
        return unit >= MIN_PRICE && unit <= MAX_PRICE && count > 0 && count <= Short.MAX_VALUE;
    }

    static boolean expired(AuctionItem a, long now) {
        return a.expiredDate <= now || a.expiration != -1 && a.expiration <= now;
    }

    static long charge(AuctionItem a, int count, long quote, boolean whole, long now, int account) {
        if (a == null || a.status != STATUS_SELLING || a.buyer != 0 || expired(a, now)
                || a.accountId == account || count > a.quantity || !priceAllowed(a.meso, count)
                || (whole && count != a.quantity) || (a.inventoryType == 1 && (count != 1 || a.quantity != 1))
                || (count < a.quantity && ItemConstants.isRechargeable(a.itemId))) return -1;
        long exact = Math.multiplyExact(a.meso, count);
        return quote == (whole ? exact : a.meso) ? exact : -1;
    }

    /** 完成页只展示当前账号能执行的操作。下架后在完成页取回，在出售页重新上架。 */
    public static int actionFor(AuctionItem a, int account) {
        if (a.accountId == account) {
            if (a.status == STATUS_TAKEN_DOWN && a.buyer == 0) return 31;
            if (a.buyer > 0 && a.bid > 0 && (a.status == STATUS_SOLD || a.status == 17)) return 30;
        }
        return a.buyerAccId == account && a.buyer > 0
                && (a.status == STATUS_SOLD || a.status == STATUS_REWARD_CLAIMED) ? 31 : 0;
    }

    static int claimed(AuctionItem a, int account, int request) {
        if (request == 0 || request != actionFor(a, account)) return -1;
        if (request == 30) return a.status == STATUS_SOLD ? STATUS_REWARD_CLAIMED : 28;
        return switch (a.status) {
            case STATUS_TAKEN_DOWN -> STATUS_RELIST_HISTORY;
            case STATUS_SOLD -> 17;
            case STATUS_REWARD_CLAIMED -> 27;
            default -> -1;
        };
    }

    static long proceeds(long gross, long deposit) {
        if (gross <= 0 || deposit < 0) return -1;
        return Math.addExact(gross / 100 * 95 + gross % 100 * 95 / 100, deposit);
    }

    static long shelfFee(Long configured) {
        // TMS282 默认 2,000。服主显式配置 0 时保留免费上架。
        return configured == null ? 2_000L : Math.max(0L, configured);
    }

    public static long shelfFee() {
        var entry = org.gms.config.GameConfig.getValueProp("server", "auction_shelf_meso");
        return shelfFee(entry == null ? null : entry.getLong("value"));
    }

    static boolean tradable(Item item, int count, long now) {
        if (item == null || count <= 0 || item.getQuantity() < count || item.getPetId() >= 0
                || item.getInventoryType().getType() < 1 || item.getInventoryType().getType() > 4
                || (item.getFlag() & (ItemConstants.LOCK | ItemConstants.SANDBOX | ItemConstants.ACCOUNT_SHARING
                | ItemConstants.MERGE_UNTRADEABLE | ItemConstants.UNTRADEABLE)) != 0
                || (item.getExpiration() != -1 && item.getExpiration() <= now + DAY)) return false;
        if ((item instanceof Equip) != (item.getInventoryType() == InventoryType.EQUIP)) return false;
        if (item instanceof Equip e && (count != 1 || item.getQuantity() != 1 || e.getRingId() >= 0
                || e.getSfTrace() != 0 || !FlameTrade.transferable(e))) return false;
        if (count != item.getQuantity() && (ItemConstants.isRechargeable(item.getItemId())
                || KarmaManipulator.hasKarmaFlag(item) || item.getSN() != 0)) return false;
        var info = ItemInformationProvider.getInstance();
        int id = item.getItemId();
        return info.itemExists(id) && !info.isCash(id) && !info.isQuestItem(id) && !info.isAccountRestricted(id)
                && !info.isUnmerchable(id) && !item.isUntradeable();
    }

    /** 角色存档事务内再次核实卖家名额。买家待领取和历史记录不占在售名额。 */
    private static void requireSpace(Connection con, int account) throws SQLException {
        {
            int count = 0;
            {
                for (StoreRow rows : AuctionDataService.using(con).requireSpaceSelectAuctionitems(account)) if (++count >= 20) throw new SQLException("auction slots full");
            }
        }
    }

    /** 同一写入点保护整单、拆单、下架、重挂与两端领取，检查预读后的原状态、数量及价格。 */
    private static void transition(Connection con, AuctionItem a, int status, int remaining, Character buyer,
                                   long bid, long now, boolean selling) throws SQLException {
        if (!tryTransition(con, a, status, remaining, buyer, bid, now, selling))
            throw new SQLException("auction snapshot changed");
    }

    private static boolean tryTransition(Connection con, AuctionItem a, int status, int remaining, Character buyer,
                                         long bid, long now, boolean selling) throws SQLException {
        return AuctionDataService.using(con).transition(status, remaining, bid, buyer == null ? a.buyer : buyer.getId(), buyer == null ? a.buyerAccId : buyer.getAccountId(), buyer == null ? a.buyerName : buyer.getName(), buyer != null || status == STATUS_TAKEN_DOWN ? now : a.buyTime, status == 18 || status == 28 ? now : a.sellReceiveTime, status == 17 || status == 27 || status == 9 ? now : a.buyReceiveTime, a.inventoryItemId, a.status, a.accountId, a.buyer, a.buyerAccId, a.quantity, a.meso, a.bid, a.startTime, selling, now) == 1;
    }

    public static boolean list(Character chr, Item item, int quantity, long price, int hours, long expectedFee) {
        long fee = shelfFee();
        if (!priceAllowed(price, quantity) || hours != 24 || fee != expectedFee || fee > chr.getMeso()
                || !tradable(item, quantity, System.currentTimeMillis())
                || item.getExpiration() != -1 && item.getExpiration() <= System.currentTimeMillis() + 2 * DAY) return false;
        Inventory bag = chr.getInventory(item.getInventoryType());
        TradeOffer offer = TradeOffer.create(bag, item, (short) quantity, (byte) 1);
        InventoryTransfer removal = InventoryTransfer.remove(bag, item, (short) quantity);
        if (offer == null || removal == null) return false;
        AuctionItem a = capture(chr, offer.item(), quantity, price, fee);
        a.position = offer.slot();
        return new AuctionSettlement(chr, -fee, removal, offer, con -> {
            requireSpace(con, a.accountId);
            if (!offer.current() || expired(a, System.currentTimeMillis())) throw new SQLException("auction item changed");
            insert(con, a);
            if (offer.item() instanceof Equip) ItemMarket.AUCTION.hold(con, a.inventoryItemId, chr.getId(), offer.item());
        }).submit();
    }

    private static AuctionItem capture(Character chr, Item item, int quantity, long price, long deposit) {
        AuctionItem a = new AuctionItem();
        a.itemType = item.getItemType();
        a.accountId = chr.getAccountId();
        a.characterId = chr.getId();
        a.ownerName = chr.getName();
        a.inventoryType = item.getInventoryType().getType();
        a.position = item.getPosition();
        a.itemId = item.getItemId();
        a.quantity = quantity;
        a.owner = item.getOwner();
        a.giftFrom = item.getGiftFrom();
        a.expiration = item.getExpiration();
        a.flag = item.getFlag();
        a.startTime = System.currentTimeMillis();
        a.expiredDate = a.startTime + DAY;
        a.meso = price;
        a.metadata = AuctionMetadata.encode(item, deposit);
        if (item instanceof Equip e) a.equip = captureEquip(e);
        return a;
    }

    public static boolean takeDown(long id, int account) {
        AuctionItem a = findByInventoryId(id);
        if (a == null || a.accountId != account || a.status != STATUS_SELLING || a.buyer != 0) return false;
        try (var store = AuctionDataService.open()) {
            transition(store.connection(), a, STATUS_TAKEN_DOWN, a.quantity, null, 0, System.currentTimeMillis(), false);
            return true;
        } catch (SQLException failed) {
            log.warn("[Auction] take down failed id={}", id, failed);
            return false;
        }
    }

    public static boolean relist(long id, Character chr) {
        AuctionItem a = findByInventoryId(id);
        if (a == null || a.accountId != chr.getAccountId() || a.status != STATUS_TAKEN_DOWN || a.buyer != 0
                || !priceAllowed(a.meso, a.quantity)) return false;
        Item original = restoreItem(a);
        if (!tradable(original, a.quantity, System.currentTimeMillis())
                || a.expiration != -1 && a.expiration <= System.currentTimeMillis() + 2 * DAY) return false;
        // 旧单变为历史，新单使用新主键与新到期时间，沿用原单实付的保证金。
        AuctionItem fresh = capture(chr, original, a.quantity, a.meso, AuctionMetadata.restore(a.metadata, original));
        return new AuctionSettlement(chr, 0, null, null, con -> {
            requireSpace(con, a.accountId);
            transition(con, a, STATUS_RELIST_HISTORY, a.quantity, null, 0, System.currentTimeMillis(), false);
            insert(con, fresh);
            if (original instanceof Equip) ItemMarket.AUCTION.hold(con, fresh.inventoryItemId, chr.getId(), original);
        }).submit();
    }

    public static int buy(long id, int amount, long quote, boolean whole, Character chr) {
        AuctionItem a = findByInventoryId(id);
        if (a == null) return 102;
        if (a.accountId == chr.getAccountId()) return 109;
        int count = whole ? a.quantity : amount;
        long total = charge(a, count, quote, whole, System.currentTimeMillis(), chr.getAccountId());
        if (total <= 0) return 102;
        if (chr.getMeso() < total) return 106;
        Item item = restoreItem(a);
        if (!tradable(item, count, System.currentTimeMillis())) return 102;
        boolean ok = new AuctionSettlement(chr, -total, null, null, con -> {
            long now = System.currentTimeMillis();
            if (a.quantity == count) {
                transition(con, a, STATUS_SOLD, count, chr, total, now, true);
            } else {
                transition(con, a, STATUS_SELLING, a.quantity - count, null, 0, now, true);
                // 拆出的成交单不带保证金。保证金只跟原单剩余数量，最后成交或撤回时退一次。
                a.quantity = count;
                a.metadata = AuctionMetadata.encode(item, 0);
                a.buyer = chr.getId();
                a.buyerAccId = chr.getAccountId();
                a.buyerName = chr.getName();
                a.buyTime = now;
                a.bid = total;
                a.status = STATUS_SOLD;
                insert(con, a);
            }
        }).submit();
        return ok ? 0 : 102;
    }

    public static int claim(long id, int request, Character chr) {
        AuctionItem a = findByInventoryId(id);
        int next = a == null ? -1 : claimed(a, chr.getAccountId(), request);
        if (next < 0) return 102;
        Item item = restoreItem(a);
        if (item == null) return 102;
        long deposit = AuctionMetadata.restore(a.metadata, item);
        long delta = 0;
        InventoryTransfer transfer = null;
        if (request == 30) {
            delta = proceeds(a.bid, deposit);
        } else {
            if (a.status == STATUS_TAKEN_DOWN) delta = deposit;
            else KarmaManipulator.toggleKarmaFlagToUntradeable(item);
            List<DropCapacity.Placement> plan = DropCapacity.exchange(chr.getClient(), List.of(item), List.of());
            if (plan == null || (transfer = InventoryTransfer.receive(plan)) == null) return 116;
        }
        if (delta < 0 || !chr.canHoldMeso(delta)) return 106;
        boolean ok = new AuctionSettlement(chr, delta, transfer, null,
                con -> claimOnce(con, a, next, chr.getAccountId(), request)).submit();
        return ok ? 0 : 102;
    }

    private static void claimOnce(Connection con, AuctionItem a, int next, int account, int request) throws SQLException {
        if (tryTransition(con, a, next, a.quantity, null, a.bid, System.currentTimeMillis(), false)) return;
        // 双方同时领取时，先提交的一方只改变了自己的领取状态和时间。
        // 同事务读回对方的时间，仅允许同一笔成交的另一方补齐。背包和钱包都只投影一次。
        if (a.status != STATUS_SOLD) throw new SQLException("auction snapshot changed");
        AuctionItem current;
        current = readItem(StoreRow.required(AuctionDataService.using(con).findByInventoryIdWhereAInventoryitemid(a.inventoryItemId)));
        int finalStatus = claimed(current, account, request);
        if (current.status != (request == 30 ? 17 : STATUS_REWARD_CLAIMED) || finalStatus < 0
                || current.accountId != a.accountId || current.characterId != a.characterId
                || current.buyer != a.buyer || current.buyerAccId != a.buyerAccId
                || current.itemId != a.itemId || current.quantity != a.quantity || current.meso != a.meso
                || current.bid != a.bid || current.startTime != a.startTime || current.buyTime != a.buyTime
                || !java.util.Objects.equals(current.metadata, a.metadata))
            throw new SQLException("auction snapshot changed");
        transition(con, current, finalStatus, a.quantity, null, a.bid, System.currentTimeMillis(), false);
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
            if ((str1.isBlank() && str2.isBlank()) || (!str1.isEmpty() && name.contains(str1)) || (!str2.isEmpty() && name.contains(str2))) {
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

    static EquipSnapshot captureEquip(Equip e) {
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
        if (a.inventoryType < 1 || a.inventoryType > 5 || a.quantity < 1 || a.quantity > Short.MAX_VALUE
                || ItemConstants.getInventoryType(a.itemId).getType() != a.inventoryType
                || (a.inventoryType == InventoryType.EQUIP.getType()) != (e != null)
                || e != null && (a.quantity != 1 || e.flag != a.flag)) return null;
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
        return AuctionMetadata.restore(a.metadata, item) < 0 ? null : item;
    }

    private static void insert(Connection con, AuctionItem a) throws SQLException {
        {
            var generatedPs = new GeneratedId();

            if (AuctionDataService.using(con).insertInsertAuctionitems(a.getItemType(), a.getCharacterId(), a.getAccountId(), a.getItemId(), a.getInventoryType(), a.getPosition(), a.getQuantity(), a.getOwner(), a.metadata, a.getPetId(), a.getFlag(), a.getExpiration(), a.getGiftFrom(), a.getUniqueId(), a.getEquipOnlyId(), a.getEspos(), a.getExtended(), a.getBid(), a.getMeso(), a.getExpiredDate(), a.isBargain(), a.getOwnerName(), a.getBuyer(), a.getBuyerAccId(), a.getBuyerName(), a.getBuyTime(), a.getSellReceiveTime(), a.getBuyReceiveTime(), a.getStartTime(), a.getStatus(), generatedPs) != 1) throw new SQLException("missing auction row");
            long generatedId = -1L;
            {
                if (generatedPs.getValue() != null) {
                    generatedId = generatedPs.required();
                }
            }
            if (generatedId <= 0) throw new SQLException("missing auction key");
            a.setInventoryItemId(generatedId);
            if (a.getEquipSnapshot() != null) {
                insertEquip(con, generatedId, a.getEquipSnapshot());
            }
        }
    }

    private static void insertEquip(Connection con, long invId, EquipSnapshot e) throws SQLException {
        if (AuctionDataService.using(con).insertEquipInsertAuctionequipment(invId, e.upgradeSlots, e.level, e.str, e.dex, e.inte, e.luk, e.hp, e.mp, e.watk, e.matk, e.wdef, e.mdef, e.acc, e.avoid, e.hands, e.speed, e.jump, e.vicious, e.itemExp, e.itemLevel, e.flag, e.potential1, e.potential2, e.potential3, e.bonusPotential1, e.bonusPotential2, e.bonusPotential3, e.potState, e.addState, e.ringId, e.limitBreak, e.addLimitPoint, e.addLimitNum, e.spark, e.soul, e.starForce, e.anvilItemId) != 1) throw new SQLException("missing auction equipment");
    }
}
