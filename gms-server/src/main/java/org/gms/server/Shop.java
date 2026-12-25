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
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.Pet;
import org.gms.client.inventory.manipulator.DropCapacity;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.constants.id.ItemId;
import org.gms.constants.inventory.ItemConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.gms.util.DatabaseConnection;
import org.gms.util.PacketCreator;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * @author Matze
 */
public class Shop {
    private static final Logger log = LoggerFactory.getLogger(Shop.class);
    private static final Set<Integer> rechargeableItems = new LinkedHashSet<>();

    private final int id;
    private final int npcId;
    private final List<ShopItem> items;

    static {
        for (int throwingStarId : ItemId.allThrowingStarIds()) {
            rechargeableItems.add(throwingStarId);
        }
        rechargeableItems.add(ItemId.BLAZE_CAPSULE);
        rechargeableItems.add(ItemId.GLAZE_CAPSULE);
        rechargeableItems.add(ItemId.BALANCED_FURY);
        rechargeableItems.remove(ItemId.DEVIL_RAIN_THROWING_STAR); // doesn't exist
        for (int bulletId : ItemId.allBulletIds()) {
            rechargeableItems.add(bulletId);
        }
    }

    private Shop(int id, int npcId) {
        this.id = id;
        this.npcId = npcId;
        items = new ArrayList<>();
    }

    private void addItem(ShopItem item) {
        items.add(item);
    }

    public void sendShop(Client c) {
        c.getPlayer().setShop(this);
        // 原生回购：发包带 per-character 回购列表，买/卖后刷新均走此处（282 Tms282ShopPackets.java:96 openShop）
        c.sendPacket(PacketCreator.getNPCShop(c, getNpcId(), items, c.getPlayer().getRepurchaseItems()));
    }

    public void buy(Client c, short slot, int itemId, short quantity) {
        // 原生回购分支：position = items.size() + index（NATIVE-REPURCHASE-PLAN.md 锁定的 wire 规范），
        // slot >= items.size() 即为回购项，与 197 MapleShop.java:121 同构。
        if (slot < 0 || quantity <= 0) {
            c.sendPacket(PacketCreator.shopTransaction((byte) 1));
            return;
        }
        if (slot >= items.size()) {
            buyRepurchased(c, slot, itemId, quantity);
            return;
        }
        ShopItem item = findBySlot(slot);
        if (item == null || item.getPrice() < 0 || item.getItemId() != itemId || quantity > item.getBuyable()
                || ((ItemConstants.getInventoryType(itemId) == InventoryType.EQUIP
                     || ItemConstants.isRechargeable(itemId) || ItemConstants.isPet(itemId)) && quantity != 1)) {
            c.sendPacket(PacketCreator.shopTransaction((byte) 1));
            return;
        }
        // 无售价且无兑换价的是充能展示项。单笔计价不能截断或按浮点数舍入。
        int amount = transactionPrice(item.getPrice() > 0 ? item.getPrice() : item.getPitch(), quantity);
        if (amount < 1) {
            c.sendPacket(PacketCreator.shopTransaction((byte) 1));
            return;
        }
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        InventoryType type = ItemConstants.getInventoryType(itemId);
        Character chr = c.getPlayer();
        Inventory inv = chr.getInventory(type);
        boolean pitch = item.getPrice() == 0;
        boolean whole = ItemConstants.isRechargeable(itemId);
        short delivered = whole ? ii.getSlotMax(c, itemId) : quantity;
        Inventory currency = pitch ? chr.getInventory(InventoryType.ETC) : null;
        inv.lockInventory();
        if (currency != null) currency.lockInventory();
        try {
            if (pitch ? currency.countById(ItemId.PERFECT_PITCH) < amount : chr.getMeso() < amount) {
                c.sendPacket(PacketCreator.shopTransaction((byte) 2));
                return;
            }
            boolean pet = ItemConstants.isPet(itemId);
            if (delivered < 1 || !InventoryManipulator.checkSpace(c, itemId, delivered, "")
                    || (pet && inv.getNumFreeSlot() < 1)
                    || (!pet && !whole && type != InventoryType.EQUIP
                        && !fitsPurchase(inv.listById(itemId), delivered, ii.getSlotMax(c, itemId), inv.getNumFreeSlot()))) {
                c.sendPacket(PacketCreator.shopTransaction((byte) 3));
                return;
            }
            boolean paid = chr.settleShop(pitch ? 0 : -amount, () -> {
                if (pet) {
                    int petId = Pet.createPet(itemId);
                    if (petId <= 0 || !InventoryManipulator.addById(c, itemId, delivered, "", petId)) return false;
                } else if (!InventoryManipulator.addById(c, itemId, delivered, "", -1)) {
                    return false;
                }
                if (pitch) {
                    InventoryManipulator.removeById(c, InventoryType.ETC, ItemId.PERFECT_PITCH, amount, false, false);
                }
                return true;
            });
            c.sendPacket(PacketCreator.shopTransaction((byte) (paid ? 0 : 3)));
        } finally {
            if (currency != null) currency.unlockInventory();
            inv.unlockInventory();
        }
    }

    // addById 先合并后分格。完整预检须匹配空署名与标记，避免半叠成功后新格不足。
    static boolean fitsPurchase(List<Item> existing, int quantity, int limit, int free) {
        if (limit < 1 || quantity < 1 || free < 0) return false;
        for (Item stack : existing) {
            if (stack.getQuantity() >= limit || !"".equals(stack.getOwner()) || stack.getFlag() != 0) continue;
            if (stack.getQuantity() < 0 || stack.getExpiration() > 0
                    || (stack.getGiftFrom() != null && !stack.getGiftFrom().isEmpty())) return false;
            quantity -= limit - stack.getQuantity();
            if (quantity <= 0) return true;
        }
        return quantity <= (long) free * limit;
    }

    static int transactionPrice(int unit, int quantity) {
        long total = (long) unit * quantity;
        return unit > 0 && quantity > 0 && total <= Integer.MAX_VALUE ? (int) total : -1;
    }

    static Item soldStack(Item original, short quantity) {
        Item copy = original.copyForTransfer();
        copy.setQuantity(quantity);
        copy.setGiftFrom(original.getGiftFrom());
        return copy;
    }

    private static boolean canSell(Item item, short quantity) {
        if (item == null) { //Basic check
            return false;
        }

        short iQuant = item.getQuantity();
        if (iQuant <= 0 || item.getPetId() != -1) {
            return false;
        }

        if (!ItemConstants.isRechargeable(item.getItemId())) {
            return iQuant != 0 && quantity <= iQuant;
        }

        return true;
    }

    private static short getSellingQuantity(Item item, short quantity) {
        if (ItemConstants.isRechargeable(item.getItemId())) {
            quantity = item.getQuantity();
        }

        return quantity;
    }

    public void sell(Client c, InventoryType type, short slot, short quantity, int expectedItemId) {
        if (slot <= 0 || type == InventoryType.UNDEFINED || quantity <= 0) {
            c.sendPacket(PacketCreator.shopTransaction((byte) 5));
            return;
        }
        Inventory inventory = c.getPlayer().getInventory(type);
        inventory.lockInventory();
        try {
            Item item = inventory.getItem(slot);
            if (item != null && item.getItemId() == expectedItemId
                    && canSell(item, quantity)) {
                quantity = getSellingQuantity(item, quantity);
                // 原生回购：卖出前先 copy 实际丢失的 Item 一份（197 MapleShop.java:270/273 new MapleShopItem(item.copy())），
                // 之后 removeFromSlot 删掉的是背包里的实例，副本留在回购列表用于原样还给玩家（保留卷轴/旗标/宠物ID）。
                Item soldCopy = soldStack(item, quantity);
                // 结算价格与玩家实收枫币一致，回购按此价扣回（197 MapleShop.java 回购按 ShopItem.price）。
                ItemInformationProvider ii = ItemInformationProvider.getInstance();
                int base = ii.getWholePrice(item.getItemId());
                double proceeds = ItemConstants.isRechargeable(expectedItemId)
                        ? base + Math.ceil(ii.getUnitPrice(expectedItemId) * quantity)
                        : (long) base * quantity;
                // 回购价沿用售价的两倍，拒绝无售价及无法按协议表示的交易。
                if (base < 0 || (ItemConstants.isRechargeable(expectedItemId) && ii.getUnitPrice(expectedItemId) < 0)
                        || !Double.isFinite(proceeds) || proceeds < 0 || proceeds > Integer.MAX_VALUE / 2) {
                    c.sendPacket(PacketCreator.shopTransaction((byte) 5));
                    return;
                }
                int recvMesos = (int) proceeds;
                int repurchasePrice = Math.max(1, recvMesos * 2);
                InventoryTransfer sale = InventoryTransfer.remove(inventory, item, quantity);
                if (sale == null || !c.getPlayer().settleShop(recvMesos, () -> sale.apply(() -> true))) {
                    c.sendPacket(PacketCreator.shopTransaction((byte) 5));
                    return;
                }
                addRepurchaseItem(c, new RepurchaseItem(item.getItemId(), quantity, repurchasePrice, soldCopy));
                sale.notifyPlayer(c.getPlayer());
                c.sendPacket(PacketCreator.shopTransaction((byte) 0x8));
                // 卖出后刷新商店包（带更新后的回购段），282 Tms282ShopPackets.java:113-116 listRefresh。
                c.getPlayer().setShop(this);
                c.sendPacket(PacketCreator.getNPCShop(c, getNpcId(), items, c.getPlayer().getRepurchaseItems()));
            } else {
                c.sendPacket(PacketCreator.shopTransaction((byte) 0x5));
            }
        } finally {
            inventory.unlockInventory();
        }
    }

    public void recharge(Client c, short slot) {
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        Inventory inventory = c.getPlayer().getInventory(InventoryType.USE);
        inventory.lockInventory();
        try {
            Item item = inventory.getItem(slot);
            if (item == null || !ItemConstants.isRechargeable(item.getItemId()) || item.getQuantity() < 0) {
                c.sendPacket(PacketCreator.shopTransaction((byte) 9));
                return;
            }
            short slotMax = ii.getSlotMax(c, item.getItemId());
            if (item.getQuantity() < slotMax) {
                double cost = Math.ceil(ii.getUnitPrice(item.getItemId()) * (slotMax - item.getQuantity()));
                if (!Double.isFinite(cost) || cost < 0 || cost > Integer.MAX_VALUE) {
                    c.sendPacket(PacketCreator.shopTransaction((byte) 9));
                    return;
                }
                int price = (int) cost;
                if (c.getPlayer().settleShop(-price, () -> {
                    item.setQuantity(slotMax);
                    return true;
                })) {
                    c.getPlayer().forceUpdateItem(item);
                    c.sendPacket(PacketCreator.shopTransaction((byte) 0x8));
                } else {
                    c.sendPacket(PacketCreator.shopTransaction((byte) 0x2));
                }
            } else {
                c.sendPacket(PacketCreator.shopTransaction((byte) 9));
            }
        } finally {
            inventory.unlockInventory();
        }
    }

    private ShopItem findBySlot(short slot) {
        return items.get(slot);
    }

    /**
     * 原生回购：从 per-character 回购列表买回一条（197 MapleShop.java:121-150 / 282 Tms282ShopPackets.java:134-142）。
     *
     * <p>position（客户端回传的 slot）= items.size() + index，故 index = slot - items.size()。
     * 按记录 price 扣款、把当日卖出的原 Item 副本原样还给玩家、从列表移除、回 RESULT_BUY，
     * 最后重发带更新回购段的 OPEN_NPC_SHOP 刷新列表。</p>
     *
     * @param slot    BUY 包回传的 position（>= items.size()）
     * @param itemId  客户端回传的道具 ID，用于防错位校验
     */
    private void buyRepurchased(Client c, short slot, int itemId, short quantity) {
        Character chr = c.getPlayer();
        List<RepurchaseItem> repurchases = chr.getRepurchaseItems();
        if (repurchases == null) {
            log.warn("[Repurchase] chr {} repurchaseItems is null on buy, slot {}", chr.getName(), slot);
            c.sendPacket(PacketCreator.shopTransaction((byte) 1));
            return;
        }
        int index = slot - items.size();
        if (index < 0 || index >= repurchases.size()) {
            // 越界：客户端回传了非法 position，可能是包编辑或列表已变更（197 同位置直接忽略）
            log.warn("[Repurchase] chr {} buy out-of-range position {} (items={}, repurchases={}), itemId {}",
                    chr.getName(), slot, items.size(), repurchases.size(), itemId);
            c.sendPacket(PacketCreator.shopTransaction((byte) 1));
            return;
        }
        RepurchaseItem entry = repurchases.get(index);
        if (entry.getItemId() != itemId || entry.getQty() != quantity) {
            log.warn("[Repurchase] chr {} itemId mismatch at position {}: expect {}, got {}",
                    chr.getName(), slot, entry.getItemId(), itemId);
            c.sendPacket(PacketCreator.shopTransaction((byte) 1));
            return;
        }
        int price = entry.getPrice();
        if (chr.getMeso() < price) {
            // RESULT_BUY 02 = 枫币不足（沿用 shopTransaction 既有结构，回购成功也回它）
            c.sendPacket(PacketCreator.shopTransaction((byte) 0x2));
            return;
        }
        Item returned = soldStack(entry.getItem(), entry.getQty());
        var placements = DropCapacity.plan(c, List.of(returned));
        InventoryTransfer transfer = placements == null ? null : InventoryTransfer.receive(placements);
        if (transfer == null || !chr.settleShop(-price, () -> transfer.apply(() -> true))) {
            c.sendPacket(PacketCreator.shopTransaction((byte) 3));
            return;
        }
        repurchases.remove(index);
        transfer.notifyPlayer(chr);
        // RESULT_BUY 00 = 成功（回购成功沿用现有 RESULT_BUY 结构）
        c.sendPacket(PacketCreator.shopTransaction((byte) 0));
        // 买回后刷新商店包（带更新后的回购段）；卖出后亦在 sell() 中同样刷新
        c.sendPacket(PacketCreator.getNPCShop(c, getNpcId(), items, repurchases));
        log.info("[Repurchase] chr {} bought back itemId {} qty {} price {} at position {}, remaining {}",
                chr.getName(), entry.getItemId(), entry.getQty(), price, slot, repurchases.size());
    }

    /**
     * 把一个回购条目加入 per-character 列表，上限 {@link Character#MAX_REPURCHASE_ITEMS} 条，
     * 满则淘汰最早一条（FIFO，197/282 原生上限 10）。
     */
    private void addRepurchaseItem(Client c, RepurchaseItem entry) {
        List<RepurchaseItem> repurchases = c.getPlayer().getRepurchaseItems();
        if (repurchases == null) {
            repurchases = new ArrayList<>();
            c.getPlayer().setRepurchaseItems(repurchases);
        }
        if (repurchases.size() >= Character.MAX_REPURCHASE_ITEMS) {
            repurchases.remove(0);
        }
        repurchases.add(entry);
    }

    public static Shop createFromDB(int id, boolean isShopId) {
        Shop ret = null;
        int shopId;
        try (Connection con = DatabaseConnection.getConnection()) {
            final String query;
            if (isShopId) {
                query = JdbcStatements.sql(Shop.class, "createFromDBSelectShops");
            } else {
                query = JdbcStatements.sql(Shop.class, "createFromDBSelectShops2");
            }

            try (PreparedStatement ps = con.prepareStatement(query)) {
                ps.setInt(1, id);

                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        shopId = rs.getInt("shopid");
                        ret = new Shop(shopId, rs.getInt("npcid"));
                    } else {
                        return null;
                    }
                }
            }

            try (PreparedStatement ps = con.prepareStatement(JdbcStatements.sql(Shop.class, "createFromDBSelectShopitems"))) {
                ps.setInt(1, shopId);

                try (ResultSet rs = ps.executeQuery()) {
                    List<Integer> recharges = new ArrayList<>(rechargeableItems);
                    while (rs.next()) {
                        if (ItemConstants.isRechargeable(rs.getInt("itemid"))) {
                            ShopItem starItem = new ShopItem((short) 1, rs.getInt("itemid"), rs.getInt("price"), rs.getInt("pitch"));
                            ret.addItem(starItem);
                            if (rechargeableItems.contains(starItem.getItemId())) {
                                recharges.remove(Integer.valueOf(starItem.getItemId()));
                            }
                        } else {
                            // 2026-12-14：普通商品可买数量上限 1000→10000（客户端购买数量弹窗读此值作上限）。
                            ret.addItem(new ShopItem((short) 10000, rs.getInt("itemid"), rs.getInt("price"), rs.getInt("pitch")));
                        }
                    }
                    for (Integer recharge : recharges) {
                        // 2026-12-14：同上，可买数量上限 1000→10000。
                        ret.addItem(new ShopItem((short) 10000, recharge, 0, 0));
                    }
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return ret;
    }

    public int getNpcId() {
        return npcId;
    }

    public int getId() {
        return id;
    }
}
