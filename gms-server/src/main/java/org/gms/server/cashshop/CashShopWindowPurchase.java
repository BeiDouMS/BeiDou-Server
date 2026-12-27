package org.gms.server.cashshop;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.DamageSkinInventory;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.Pet;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.constants.id.ItemId;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.server.Server;
import org.gms.server.CashShop;
import org.gms.service.SlotPurchaseService;
import org.gms.util.I18nUtil;
import org.gms.server.ItemInformationProvider;
import org.gms.util.PacketCreator;
import org.gms.util.Pair;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;

import static java.util.concurrent.TimeUnit.DAYS;
import static java.util.concurrent.TimeUnit.HOURS;

/**
 * 窗口版现金商城购买路径：购物车为原子操作（先校验全部，再发货，最后扣点）。
 * <p>
 * 虚拟 SKU 直接履约、不发背包实物：背包扩展券走 {@link InventorySlotCashItems}，
 * 伤害皮肤本体走 {@link DamageSkinCashItems} / {@link DamageSkinInventory} 解锁并刷新客户端皮肤列表。
 * 其余校验（slotMax / 余额 / 背包空间 / 唯一道具 / 宠物行）、发货与扣点事务完整保留。
 */
public final class CashShopWindowPurchase {
    private static final Logger log = LoggerFactory.getLogger(CashShopWindowPurchase.class);

    public static final int MAX_CART = 24;

    private CashShopWindowPurchase() {
    }

    public record Result(int code, int failedSn, int delivered, int spent) {
        public boolean ok() {
            return code == CashShopWindowPackets.BUY_OK;
        }
    }

    private static Item toItem(CashShopCatalog.Row r) {
        final int itemId = r.itemId();
        int petId = -1;
        if (ItemConstants.isPet(itemId)) {
            petId = Pet.createPet(itemId);
        }

        final Item item;
        if (ItemConstants.getInventoryType(itemId) == InventoryType.EQUIP) {
            item = ItemInformationProvider.getInstance().getEquipById(itemId);
        } else {
            item = new Item(itemId, (short) 0, (short) r.count(), petId);
        }
        if (item == null) {
            return null;
        }

        // Catalog often stores period=0 for pets; WZ info/life and Commodity default
        // are 90 days. Leaving expiration at -1 makes getDriedPets() treat them as
        // dead dolls ( -1 < now ) and the client shows iconD.
        int periodDays = r.period();
        if (ItemConstants.isPet(itemId) && periodDays <= 0) {
            periodDays = 90;
        }
        if (periodDays > 0) {
            final long now = Server.getInstance().getCurrentTime();
            if (periodDays == 1) {
                switch (itemId) {
                    case ItemId.DROP_COUPON_2X_4H, ItemId.EXP_COUPON_2X_4H ->
                            item.setExpiration(now + HOURS.toMillis(4));
                    case ItemId.EXP_COUPON_3X_2H ->
                            item.setExpiration(now + HOURS.toMillis(2));
                    default -> item.setExpiration(now + DAYS.toMillis(1));
                }
            } else {
                item.setExpiration(now + DAYS.toMillis(periodDays));
            }
        }
        item.setSN(r.itemId());
        return item;
    }

    private static boolean isInventorySlotCoupon(int itemId) {
        return InventorySlotCashItems.isSlotCoupon(itemId);
    }

    static Result buySlots(Client c, Character chr, int[] itemIds) {
        int[] amounts = new int[5];
        long total = 0;
        for (int itemId : itemIds) {
            var spec = InventorySlotCashItems.get(itemId);
            if (spec == null) {
                chr.dropMessage(1, I18nUtil.getMessage("SlotPurchase.separate"));
                return new Result(CashShopWindowPackets.BUY_BAD_CART, itemId, 0, 0);
            }
            CashShopCatalog.Row row = CashShopCatalog.byItemId(itemId);
            if (row == null || row.itemId() != itemId || row.price() <= 0 || row.count() != 1) {
                return new Result(CashShopWindowPackets.BUY_BAD_CART, itemId, 0, 0);
            }
            amounts[spec.invType()] += spec.qty();
            total += row.price();
        }
        if (total > chr.getCashShop().getCash(CashShop.NX_CREDIT)) {
            return new Result(CashShopWindowPackets.BUY_NO_NX, 0, 0, 0);
        }
        for (int type = 1; type <= 4; type++) {
            if (amounts[type] > 0 && !chr.canGainSlots(type, amounts[type])) {
                return new Result(CashShopWindowPackets.BUY_BAD_CART, 0, 0, 0);
            }
        }
        if (!SlotPurchaseService.purchase(c, chr, CashShop.NX_CREDIT, (int) total, amounts)) {
            if (c.isSessionActive()) chr.dropMessage(1, I18nUtil.getMessage("SlotPurchase.retry"));
            return new Result(CashShopWindowPackets.BUY_BAD_CART, 0, 0, 0);
        }
        for (int type = 1; type <= 4; type++) {
            if (amounts[type] > 0) c.sendPacket(PacketCreator.updateInventorySlotLimit(type, chr.getSlots(type)));
        }
        return new Result(CashShopWindowPackets.BUY_OK, 0, itemIds.length, (int) total);
    }

    /** 扩栏券使用独立的整单事务，不能与其他提交路径混用。 */
    public static Result buy(Client c, Character chr, int[] sns) {
        if (sns == null || sns.length == 0 || sns.length > MAX_CART) {
            return new Result(CashShopWindowPackets.BUY_BAD_CART, 0, 0, 0);
        }
        if (!c.tryacquireClient()) {
            return new Result(CashShopWindowPackets.BUY_BUSY, 0, 0, 0);
        }
        try {
            for (int itemId : sns) {
                if (isInventorySlotCoupon(itemId)) return buySlots(c, chr, sns);
            }
            final ItemInformationProvider ii = ItemInformationProvider.getInstance();

            final List<CashShopCatalog.Row> items = new ArrayList<>(sns.length);
            for (int itemId : sns) {
                final CashShopCatalog.Row r = CashShopCatalog.byItemId(itemId);
                if (r == null) {
                    return new Result(CashShopWindowPackets.BUY_BAD_CART, itemId, 0, 0);
                }
                // 扩展背包栏券 / 伤害皮肤本体均为虚拟 SKU，无 WZ 实物，跳过 slotMax 校验
                if (!isInventorySlotCoupon(r.itemId()) && !DamageSkinCashItems.isCashSku(r.itemId())
                        && ii.getSlotMax(c, r.itemId()) <= 0) {
                    return new Result(CashShopWindowPackets.BUY_UNKNOWN_ITEM, itemId, 0, 0);
                }
                if (DamageSkinCashItems.isCashSku(r.itemId())) {
                    final int skinId = DamageSkinCashItems.toSkinId(r.itemId());
                    if (skinId <= 0 || skinId == DamageSkinInventory.DEFAULT_SKIN_ID) {
                        return new Result(CashShopWindowPackets.BUY_UNKNOWN_ITEM, itemId, 0, 0);
                    }
                }
                items.add(r);
            }

            long total = 0;
            for (CashShopCatalog.Row r : items) {
                total += r.price();
            }
            final CashShop cs = chr.getCashShop();
            if (total > cs.getCash(CashShop.NX_CREDIT)) {
                return new Result(CashShopWindowPackets.BUY_NO_NX, 0, 0, 0);
            }

            final List<Pair<Item, InventoryType>> probes = new LinkedList<>();
            final List<Integer> uniques = new LinkedList<>();
            final Set<Integer> restricted = new HashSet<>();
            final Set<Integer> skinIds = new HashSet<>();
            int petLines = 0;
            for (CashShopCatalog.Row r : items) {
                final int itemId = r.itemId();
                if (DamageSkinCashItems.isCashSku(itemId)) {
                    final int skinId = DamageSkinCashItems.toSkinId(itemId);
                    if (chr.getDamageSkinInventory().ownsSkin(skinId) || !skinIds.add(skinId)) {
                        return new Result(CashShopWindowPackets.BUY_BAD_CART, itemId, 0, 0);
                    }
                    continue;
                }
                if (ii.isPickupRestricted(itemId) && !restricted.add(itemId)) {
                    return new Result(CashShopWindowPackets.BUY_BAD_CART, r.itemId(), 0, 0);
                }
                uniques.add(itemId);

                if (ItemConstants.isPet(itemId)) {
                    petLines++;
                    continue;
                }
                probes.add(new Pair<>(new Item(itemId, (short) 0, (short) r.count()),
                        ItemConstants.getInventoryType(itemId)));
            }
            if (!uniques.isEmpty() && !chr.canHoldUniques(uniques)) {
                return new Result(CashShopWindowPackets.BUY_BAD_CART, 0, 0, 0);
            }
            if (!probes.isEmpty() && !Inventory.checkSpots(chr, probes)) {
                return new Result(CashShopWindowPackets.BUY_INVENTORY_FULL, 0, 0, 0);
            }
            if (petLines > 0) {
                int cashLines = petLines;
                for (CashShopCatalog.Row r : items) {
                    final int id = r.itemId();
                    if (!ItemConstants.isPet(id)
                            && ItemConstants.getInventoryType(id) == InventoryType.CASH) {
                        cashLines++;
                    }
                }
                if (chr.getInventory(InventoryType.CASH).isFull(cashLines - 1)) {
                    return new Result(CashShopWindowPackets.BUY_INVENTORY_FULL, 0, 0, 0);
                }
            }

            int delivered = 0;
            boolean unlockedSkin = false;
            for (CashShopCatalog.Row r : items) {
                if (DamageSkinCashItems.isCashSku(r.itemId())) {
                    final int skinId = DamageSkinCashItems.toSkinId(r.itemId());
                    if (!chr.getDamageSkinInventory().addSkin(chr.getId(), skinId)) {
                        return new Result(CashShopWindowPackets.BUY_BAD_CART, r.itemId(), delivered, 0);
                    }
                    unlockedSkin = true;
                    delivered++;
                    continue;
                }
                final Item built = toItem(r);
                if (built == null) {
                    log.error("Cash Shop cart: could not build item {} for {}",
                            r.itemId(), chr.getName());
                    return new Result(CashShopWindowPackets.BUY_UNKNOWN_ITEM, r.itemId(), delivered, 0);
                }
                if (!InventoryManipulator.addFromDrop(c, built, false)) {
                    log.error("Cash Shop cart: addFromDrop refused itemId {} for {}; {} free",
                            r.itemId(), chr.getName(), delivered);
                    return new Result(CashShopWindowPackets.BUY_INVENTORY_FULL, r.itemId(), delivered, 0);
                }
                delivered++;
            }

            cs.gainCash(CashShop.NX_CREDIT, (int) -total);

            if (unlockedSkin) {
                c.sendPacket(PacketCreator.damageSkinInventory(chr));
            }

            log.info("{} bought {} cash item(s) for {} NX from the Cash Shop window",
                    chr.getName(), delivered, total);
            return new Result(CashShopWindowPackets.BUY_OK, 0, delivered, (int) total);
        } catch (Exception e) {
            log.error("Cash Shop window: cart purchase failed for {}", chr.getName(), e);
            return new Result(CashShopWindowPackets.BUY_UNKNOWN_ITEM, 0, 0, 0);
        } finally {
            c.releaseClient();
        }
    }

    /** 与 CashOperationHandler 0x06 mode0 同价同量：4000 点券 → +4 格。 */
    public static final int EXPAND_SLOT_COST = 4000;
    public static final int EXPAND_SLOT_QTY = 4;

    public enum ExpandResult {
        OK,
        NO_NX,
        FULL,
        CASH_TAB,
        BAD_TYPE,
        FAILED
    }

    /**
     * 频道侧背包扩容（不要求商城 Stage）。{@code invType} 为 {@link InventoryType#getType()}（1..4）。
     * {@code cashType} 当前强制按 {@link CashShop#NX_CREDIT} 扣点（与背包扩充 UX 一致）。
     */
    public static ExpandResult expandInventorySlots(Character chr, int cashType, int invType) {
        if (invType == InventoryType.CASH.getType()) {
            return ExpandResult.CASH_TAB;
        }
        if (invType < InventoryType.EQUIP.getType() || invType > InventoryType.ETC.getType()) {
            return ExpandResult.BAD_TYPE;
        }
        // UX: 4000 NX only（客户端可带 cashType，非点券时仍按 NX_CREDIT 扣）。
        if (cashType != CashShop.NX_CREDIT) {
            log.debug("expandSlots: cashType={} ignored; charging NX_CREDIT", cashType);
        }
        final int payType = CashShop.NX_CREDIT;
        final CashShop cs = chr.getCashShop();
        if (cs.getCash(payType) < EXPAND_SLOT_COST) {
            return ExpandResult.NO_NX;
        }
        if (!chr.canGainSlots(invType, EXPAND_SLOT_QTY)) {
            return ExpandResult.FULL;
        }
        Client client = chr.getClient();
        if (client == null || !client.tryacquireClient()) return ExpandResult.FAILED;
        try {
            if (!SlotPurchaseService.purchase(client, chr, payType, EXPAND_SLOT_COST, invType, EXPAND_SLOT_QTY)) {
                return ExpandResult.FAILED;
            }
            client.sendPacket(PacketCreator.updateInventorySlotLimit(invType, chr.getSlots(invType)));
            return ExpandResult.OK;
        } finally {
            client.releaseClient();
        }
    }
}
