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

import org.gms.dao.model.StoreRow;
import org.gms.service.persistence.CashShopDataService;

import lombok.Getter;
import net.jcip.annotations.GuardedBy;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ItemFactory;
import org.gms.config.GameConfig;
import org.gms.constants.id.ItemId;
import org.gms.constants.inventory.ItemConstants;
import org.gms.dao.mapper.MtsPurchaseMapper.Offer;
import org.gms.dao.entity.ModifiedCashItemDO;
import org.gms.dao.entity.WishlistsDO;
import org.gms.manager.ServerManager;
import org.gms.model.pojo.CashCategory;
import org.gms.net.server.Server;
import org.gms.provider.Data;
import org.gms.provider.DataProvider;
import org.gms.provider.DataProviderFactory;
import org.gms.provider.DataTool;
import org.gms.provider.wz.WZFiles;
import org.gms.service.MtsPurchaseService;
import org.gms.service.CashShopService;
import org.gms.service.CharacterService;
import org.gms.service.ItemContainerVersion;
import org.gms.util.Pair;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

/*
 * @author Flav
 * @author Ponk
 */
public class CashShop {
    public static final int NX_CREDIT = 1;
    public static final int MAPLE_POINT = 2;
    public static final int NX_PREPAID = 4;
    public static final int MAX_CASH_INVENTORY_SAFE = 1000;

    private final int accountId;
    private final int characterId;
    private int nxCredit;
    private int maplePoint;
    private int nxPrepaid;
    private long mtsWalletVersion;
    private volatile boolean opened;
    private boolean mts;
    private Map<Integer, Offer> listings = Map.of();
    private Map<Integer, Offer> cart = Map.of();
    private ItemFactory factory;
    private final ItemContainerVersion storeVersion = new ItemContainerVersion();
    private final List<Item> inventory = new ArrayList<>();
    private final List<Integer> wishList = new ArrayList<>();
    private int notes = 0;
    private final Lock lock = new ReentrantLock();
    private static final CharacterService characterService = ServerManager.getApplicationContext().getBean(CharacterService.class);

    public CashShop(int accountId, int characterId, int jobType) {
        this.accountId = accountId;
        this.characterId = characterId;

        if (!GameConfig.getServerBoolean("use_joint_cash_shop_inventory")) {
            switch (jobType) {
                case 0:
                    factory = ItemFactory.CASH_EXPLORER;
                    break;
                case 1:
                    factory = ItemFactory.CASH_CYGNUS;
                    break;
                case 2:
                    factory = ItemFactory.CASH_ARAN;
                    break;
                case 10: // Zero (10112). Keep separate when shared cash storage is off.
                    factory = ItemFactory.CASH_ZERO;
                    break;
            }
        } else {
            factory = ItemFactory.CASH_OVERALL;
        }

        // 余额与版本必须来自同一行的同一份数据库快照。
        var wallet = MtsPurchaseService.loadWallet(accountId);
        this.nxCredit = wallet.credit();
        this.maplePoint = wallet.points();
        this.nxPrepaid = wallet.prepaid();
        this.mtsWalletVersion = wallet.version();

        try {
            for (Pair<Item, InventoryType> item : factory.loadItems(accountId, false, storeVersion)) {
                inventory.add(item.getLeft());
            }
            trimToSafeInventoryLimit();
        } catch (SQLException e) {
            throw new RuntimeException(e);
        }

        List<WishlistsDO> wishlistsDOList = characterService.getWishlistsByCharacter(characterId);
        wishlistsDOList.forEach(wishlistsDO -> wishList.add(wishlistsDO.getSn()));
    }

    public static class CashItemFactory {
        @Getter
        private static volatile Map<Integer, ModifiedCashItemDO> items = new HashMap<>();
        private static volatile Map<Integer, List<Integer>> packages = new HashMap<>();
        @Getter
        private static final List<CashCategory> cashCategories = new ArrayList<>();
        @Getter
        private static final Map<Integer, ModifiedCashItemDO> modifiedCashItems = new HashMap<>();

        public static void loadAllCashItems() {
            DataProvider etc = DataProviderFactory.getDataProvider(WZFiles.ETC);

            Map<Integer, ModifiedCashItemDO> loadedItems = new HashMap<>();
            for (Data item : etc.getData("Commodity.img").getChildren()) {
                int sn = DataTool.getIntConvert("SN", item);
                int itemId = DataTool.getIntConvert("ItemId", item);
                int price = DataTool.getIntConvert("Price", item, 0);
                long period = DataTool.getIntConvert("Period", item, 1);
                short count = (short) DataTool.getIntConvert("Count", item, 1);
                int onSale = DataTool.getIntConvert("OnSale", item, 0);
                Integer priority = DataTool.getInteger("Priority", item);
                // 我猜的
                Integer bonus = DataTool.getInteger("Bonus", item);
                Integer maplePoint = DataTool.getInteger("MaplePoint", item);
                Integer meso = DataTool.getInteger("Meso", item);
                Integer forPremiumUser = DataTool.getInteger("ForPremiumUser", item);
                Integer gender = DataTool.getInteger("Gender", item);
                Integer clz = DataTool.getInteger("Class", item);
                // limit一堆问号，是有问题还是就是这样？暂不解析这个字段
//                Integer limit = DataTool.getInteger("Limit", item);
                Integer pbCash = DataTool.getInteger("PbCash", item);
                Integer pbPoint = DataTool.getInteger("PbPoint", item);
                Integer pbGift = DataTool.getInteger("PbGift", item);
                Integer packageSN = DataTool.getInteger("PackageSN", item);
                loadedItems.put(sn, ModifiedCashItemDO.builder()
                        .sn(sn)
                        .itemId(itemId)
                        .count(count)
                        .price(price)
                        .bonus(bonus)
                        .priority(priority)
                        .period(period == 0 ? 90 : period)
                        .maplePoint(maplePoint)
                        .meso(meso)
                        .forPremiumUser(forPremiumUser)
                        .commodityGender(gender)
                        .onSale(onSale)
                        .clz(clz)
//                        .limit(limit)
                        .pbCash(pbCash)
                        .pbPoint(pbPoint)
                        .pbGift(pbGift)
                        .packageSn(packageSN)
                        .build());
            }
            CashItemFactory.items = loadedItems;

            Map<Integer, List<Integer>> loadedPackages = new HashMap<>();
            for (Data cashPackage : etc.getData("CashPackage.img").getChildren()) {
                List<Integer> cPackage = new ArrayList<>();

                for (Data item : cashPackage.getChildByPath("SN").getChildren()) {
                    cPackage.add(Integer.parseInt(item.getData().toString()));
                }

                loadedPackages.put(Integer.parseInt(cashPackage.getName()), cPackage);
            }
            CashItemFactory.packages = loadedPackages;

            loadCashCategories();
            loadAllModifiedCashItems();
        }

        public static void loadAllModifiedCashItems() {
            modifiedCashItems.clear();
            CashShopService cashShopService = ServerManager.getApplicationContext().getBean(CashShopService.class);
            cashShopService.loadAllModifiedCashItems().forEach(modifiedCashItemDO -> modifiedCashItems.put(modifiedCashItemDO.getSn(), modifiedCashItemDO));
        }

        private static void loadCashCategories() {
            modifiedCashItems.clear();
            CashShopService cashShopService = ServerManager.getApplicationContext().getBean(CashShopService.class);
            cashCategories.addAll(cashShopService.getAllCategoryList());
        }

        public static Optional<ModifiedCashItemDO> getRandomCashItem() {
            if (items.isEmpty()) {
                return Optional.empty();
            }

            List<ModifiedCashItemDO> itemPool = items.values().stream()
                    .filter(ModifiedCashItemDO::isSelling)
                    .filter(cashItem -> !ItemId.isCashPackage(cashItem.getItemId()))
                    .toList();
            return Optional.of(getRandomItem(itemPool));
        }

        private static ModifiedCashItemDO getRandomItem(List<ModifiedCashItemDO> items) {
            return items.get(new Random().nextInt(items.size()));
        }

        public static ModifiedCashItemDO getItem(int sn) {
            ModifiedCashItemDO cashItemDO = items.get(sn);
            if(cashItemDO == null) {
                return null;
            }
            ModifiedCashItemDO dbItemDO = modifiedCashItems.get(sn);
            ModifiedCashItemDO returnDo = cashItemDO.clone();
            if (dbItemDO != null) {
                returnDo.setItemId(Optional.ofNullable(dbItemDO.getItemId()).orElse(cashItemDO.getItemId()));
                returnDo.setPrice(Optional.ofNullable(dbItemDO.getPrice()).orElse(cashItemDO.getPrice()));
                returnDo.setPeriod(Optional.ofNullable(dbItemDO.getPeriod()).orElse(cashItemDO.getPeriod()));
                returnDo.setPriority(Optional.ofNullable(dbItemDO.getPriority()).orElse(cashItemDO.getPriority()));
                returnDo.setCount(Optional.ofNullable(dbItemDO.getCount()).orElse(cashItemDO.getCount()));
                returnDo.setOnSale(Optional.ofNullable(dbItemDO.getOnSale()).orElse(cashItemDO.getOnSale()));
                returnDo.setBonus(Optional.ofNullable(dbItemDO.getBonus()).orElse(cashItemDO.getBonus()));
                returnDo.setMaplePoint(Optional.ofNullable(dbItemDO.getMaplePoint()).orElse(cashItemDO.getMaplePoint()));
                returnDo.setMeso(Optional.ofNullable(dbItemDO.getMeso()).orElse(cashItemDO.getMeso()));
                returnDo.setForPremiumUser(Optional.ofNullable(dbItemDO.getForPremiumUser()).orElse(cashItemDO.getForPremiumUser()));
                returnDo.setCommodityGender(Optional.ofNullable(dbItemDO.getCommodityGender()).orElse(cashItemDO.getCommodityGender()));
                returnDo.setClz(Optional.ofNullable(dbItemDO.getClz()).orElse(cashItemDO.getClz()));
                returnDo.setLimit(Optional.ofNullable(dbItemDO.getLimit()).orElse(cashItemDO.getLimit()));
                returnDo.setPbCash(Optional.ofNullable(dbItemDO.getPbCash()).orElse(cashItemDO.getPbCash()));
                returnDo.setPbPoint(Optional.ofNullable(dbItemDO.getPbPoint()).orElse(cashItemDO.getPbPoint()));
                returnDo.setPbGift(Optional.ofNullable(dbItemDO.getPbGift()).orElse(cashItemDO.getPbGift()));
                returnDo.setPackageSn(Optional.ofNullable(dbItemDO.getPackageSn()).orElse(cashItemDO.getPackageSn()));
            }
            return returnDo;
        }

        public static ModifiedCashItemDO getWzItem(int sn) {
            return items.get(sn);
        }

        public static List<Item> getPackage(int itemId) {
            List<Item> cashPackage = new ArrayList<>();

            for (int sn : packages.get(itemId)) {
                cashPackage.add(getItem(sn).toItem());
            }

            return cashPackage;
        }

        public static boolean isPackage(int itemId) {
            return packages.containsKey(itemId);
        }

    }

    public record CashShopSurpriseResult(Item usedCashShopSurprise, Item reward) {
    }

    public synchronized int getCash(int type) {
        return switch (type) {
            case NX_CREDIT -> nxCredit;
            case MAPLE_POINT -> maplePoint;
            case NX_PREPAID -> nxPrepaid;
            default -> 0;
        };

    }

    public synchronized void gainCash(int type, int cash) {
        switch (type) {
            case NX_CREDIT -> nxCredit += cash;
            case MAPLE_POINT -> maplePoint += cash;
            case NX_PREPAID -> nxPrepaid += cash;
        }
    }

    public void gainCash(int type, ModifiedCashItemDO buyItem, int world) {
        gainCash(type, buyItem, world, 1);
    }

    // 2026-12-04：抵用券(NX_PREPAID=4)购买按点卷价×2扣费（用户拍板的自定义规则）。
    public void gainCash(int type, ModifiedCashItemDO buyItem, int world, int multiplier) {
        gainCash(type, -buyItem.getPrice() * multiplier);
        if (!GameConfig.getServerBoolean("use_enforce_item_suggestion")) {
            Server.getInstance().getWorld(world).addCashItemBought(buyItem.getSn());
        }
    }

    public boolean isOpened() {
        return opened;
    }

    public synchronized void open(boolean b) {
        opened = b;
        mts = false;
        listings = cart = Map.of();
    }

    public synchronized void openMts() {
        open(true);
        mts = true;
    }

    public synchronized boolean isMts() {
        return opened && mts;
    }

    public synchronized void rememberOffers(List<MTSItemInfo> rows, boolean fromCart) {
        if (!isMts()) return;
        var page = new HashMap<Integer, Offer>();
        for (var row : rows) {
            Item item = row.getItem();
            page.put(row.getID(), new Offer(row.getID(), row.getSellerId(), item.getItemId(),
                    item.getQuantity(), row.getPrice()));
        }
        if (fromCart) cart = Map.copyOf(page);
        else listings = Map.copyOf(page);
    }

    public synchronized Offer offer(int listing, boolean fromCart) {
        return isMts() ? (fromCart ? cart : listings).get(listing) : null;
    }

    public synchronized long mtsWalletVersion() {
        return mtsWalletVersion;
    }

    /** 仅发布数据库已确认的结果。原余额或版本已变化时由结算方冻结旧会话。 */
    public synchronized boolean publishMts(int before, int after, long nextVersion) {
        if (nxPrepaid != before || after < 0 || nextVersion <= 0 || nextVersion - 1 != mtsWalletVersion) return false;
        nxPrepaid = after;
        mtsWalletVersion = nextVersion;
        return true;
    }

    public List<Item> getInventory() {
        lock.lock();
        try {
            return Collections.unmodifiableList(inventory);
        } finally {
            lock.unlock();
        }
    }

    public Item findByCashId(int cashId) {
        boolean isRing;
        Equip equip = null;
        for (Item item : getInventory()) {
            if (item.getInventoryType().equals(InventoryType.EQUIP)) {
                equip = (Equip) item;
                isRing = equip.getRingId() > -1;
            } else {
                isRing = false;
            }

            if ((item.getPetId() > -1 ? item.getPetId() : isRing ? equip.getRingId() : item.getCashId()) == cashId) {
                return item;
            }
        }

        return null;
    }

    public boolean addToInventory(Item item) {
        lock.lock();
        try {
            if (inventory.size() >= MAX_CASH_INVENTORY_SAFE) {
                return false;
            }
            factory.receive(item, accountId);
            inventory.add(item);
            return true;
        } finally {
            lock.unlock();
        }
    }

    public boolean canAddToInventory(int itemCount) {
        lock.lock();
        try {
            return inventory.size() + itemCount <= MAX_CASH_INVENTORY_SAFE;
        } finally {
            lock.unlock();
        }
    }

    public int getInventoryLimit() {
        return MAX_CASH_INVENTORY_SAFE;
    }

    public int getInventorySize() {
        lock.lock();
        try {
            return inventory.size();
        } finally {
            lock.unlock();
        }
    }

    public void removeFromInventory(Item item) {
        lock.lock();
        try {
            inventory.remove(item);
        } finally {
            lock.unlock();
        }
    }

    public List<Integer> getWishList() {
        return wishList;
    }

    public void clearWishList() {
        wishList.clear();
    }

    public void addToWishList(int sn) {
        wishList.add(sn);
    }

    public void gift(int recipient, String from, String message, int sn) {
        gift(recipient, from, message, sn, -1);
    }

    public void gift(int recipient, String from, String message, int sn, int ringid) {
        try (var store = CashShopDataService.open()) {
            store.giftInsertGifts(recipient, from, message, sn, ringid);
        } catch (SQLException sqle) {
            sqle.printStackTrace();
        }
    }

    public List<Pair<Item, String>> loadGifts() {
        List<Pair<Item, String>> gifts = new ArrayList<>();

        try (var store = CashShopDataService.open()) {
            {
                {
                    for (StoreRow rs : store.loadGiftsSelectGifts(characterId)) {
                        ModifiedCashItemDO cItem = CashItemFactory.getItem(rs.getInt("sn"));
                        Item item = cItem.toItem();
                        Equip equip = null;
                        item.setGiftFrom(rs.getString("from"));
                        int itemsToStore = 1;
                        if (CashItemFactory.isPackage(cItem.getItemId())) {
                            itemsToStore = CashItemFactory.getPackage(cItem.getItemId()).size();
                        }
                        if (!canAddToInventory(itemsToStore)) {
                            continue;
                        }
                        notes++;
                        if (item.getInventoryType().equals(InventoryType.EQUIP)) {
                            equip = (Equip) item;
                            equip.setRingId(rs.getInt("ringid"));
                            gifts.add(new Pair<>(equip, rs.getString("message")));
                        } else {
                            gifts.add(new Pair<>(item, rs.getString("message")));
                        }

                        if (CashItemFactory.isPackage(cItem.getItemId())) { //Packages never contains a ring
                            for (Item packageItem : CashItemFactory.getPackage(cItem.getItemId())) {
                                packageItem.setGiftFrom(rs.getString("from"));
                                addToInventory(packageItem);
                            }
                        } else {
                            addToInventory(equip == null ? item : equip);
                        }
                    }
                }
            }

            store.loadGiftsDeleteGifts(characterId);
        } catch (SQLException sqle) {
            sqle.printStackTrace();
        }

        return gifts;
    }

    public int getAvailableNotes() {
        return notes;
    }

    public void decreaseNotes() {
        notes--;
    }

    public void save(Connection con, ItemContainerVersion.Batch versions) throws SQLException {
        // 调用方已持有角色监视器，读取内存时不跨 JDBC 持有钱包锁。
        int credit, points, prepaid;
        long version;
        synchronized (this) {
            credit = nxCredit;
            points = maplePoint;
            prepaid = nxPrepaid;
            version = mtsWalletVersion;
        }
        MtsPurchaseService.checkSaveVersion(con, accountId, version);
        CashShopDataService.using(con).saveUpdateAccounts(credit, points, prepaid, accountId);

        List<Pair<Item, InventoryType>> itemsWithType = new ArrayList<>();

        List<Item> inv = getInventory();
        for (Item item : inv) {
            itemsWithType.add(new Pair<>(item, item.getInventoryType()));
        }

        factory.saveItems(itemsWithType, accountId, con, storeVersion, versions);

        CashShopDataService.using(con).saveDeleteWishlists(characterId);

        {
            for (int sn : wishList) {
                // TODO: batch insert

                CashShopDataService.using(con).saveInsertWishlists(characterId, sn);
            }
        }
    }

    public Optional<CashShopSurpriseResult> openCashShopSurprise(long cashId) {
        lock.lock();
        try {
            Optional<Item> maybeCashShopSurprise = getItemByCashId(cashId);
            if (maybeCashShopSurprise.isEmpty() ||
                    maybeCashShopSurprise.get().getItemId() != ItemId.CASH_SHOP_SURPRISE) {
                return Optional.empty();
            }

            Item cashShopSurprise = maybeCashShopSurprise.get();
            if (cashShopSurprise.getQuantity() <= 0) {
                return Optional.empty();
            }

            if (getItemsSize() >= 100) {
                return Optional.empty();
            }

            Optional<ModifiedCashItemDO> cashItemReward = CashItemFactory.getRandomCashItem();
            if (cashItemReward.isEmpty()) {
                return Optional.empty();
            }

            short newQuantity = (short) (cashShopSurprise.getQuantity() - 1);
            cashShopSurprise.setQuantity(newQuantity);
            if (newQuantity <= 0) {
                removeFromInventory(cashShopSurprise);
            }

            Item itemReward = cashItemReward.get().toItem();
            addToInventory(itemReward);

            return Optional.of(new CashShopSurpriseResult(cashShopSurprise, itemReward));
        } finally {
            lock.unlock();
        }
    }

    @GuardedBy("lock")
    private Optional<Item> getItemByCashId(long cashId) {
        return inventory.stream()
                .filter(item -> item.getCashId() == cashId)
                .findAny();
    }

    public int getItemsSize() {
        lock.lock();
        try {
            return inventory.size();
        } finally {
            lock.unlock();
        }
    }

    private void trimToSafeInventoryLimit() {
        lock.lock();
        try {
            if (inventory.size() <= MAX_CASH_INVENTORY_SAFE) {
                return;
            }
            inventory.subList(MAX_CASH_INVENTORY_SAFE, inventory.size()).clear();
        } finally {
            lock.unlock();
        }
    }

    public static Item generateCouponItem(int itemId, short quantity) {
        return ModifiedCashItemDO.builder()
                .sn(77777777)
                .itemId(itemId)
                .price(777)
                // A zero-day period expires immediately in ModifiedCashItemDO.toItem().
                .period(ItemConstants.isPet(itemId) ? 30L : -1L)
                .count(quantity)
                .onSale(1)
                .priority(0)
                .build()
                .toItem();
    }
}
