package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.manipulator.DropCapacity;
import org.gms.constants.id.ItemId;
import org.gms.constants.inventory.ItemConstants;
import org.gms.server.ItemInformationProvider;

import java.util.List;

/** 197 UseCashItemHandler 的铁砧顺序为外观、功能。192 的特价砧子与普通铁砧共用限制。 */
final class AnvilUse {
    static final int GIFT = 2028093;

    private AnvilUse() {}

    static String apply(Character chr, short source, int id, short first, short second, int firstId, int secondId) {
        if (chr == null || !chr.isAlive()) return "当前状态不能使用铁砧。";
        var result = settle(chr.getInventory(InventoryType.CASH), chr.getInventory(InventoryType.EQUIP),
                chr.getInventory(InventoryType.USE), source, id, first, second, firstId, secondId,
                ItemInformationProvider.getInstance());
        if (result.error() != null) return result.error();
        result.hammer().notifyPlayer(chr);
        result.skin().notifyPlayer(chr);
        chr.forceUpdateItem(result.target());
        result.gift().notifyPlayer(chr);
        chr.message("外观已合成，外观装备和铁砧已消耗。获得匠人的礼物 ×1。");
        return null;
    }

    record Result(String error, Equip target, InventoryTransfer hammer, InventoryTransfer skin, InventoryTransfer gift) {
        static Result reject(String reason) { return new Result(reason, null, null, null, null); }
    }

    static Result settle(Inventory cash, Inventory gear, Inventory use, short source, int id,
                         short first, short second, int firstId, int secondId, ItemInformationProvider info) {
        if (cash.getType() != InventoryType.CASH || gear.getType() != InventoryType.EQUIP
                || use.getType() != InventoryType.USE || first == second || first <= 0 || second <= 0
                || source <= 0 || first > gear.getSlotLimit() || second > gear.getSlotLimit()
                || source > cash.getSlotLimit() || !compatible(id, firstId, secondId)) {
            return Result.reject(id == 5062402 ? "勋章铁砧需要两枚不同格的勋章。" : "请选择不同格、同种类且性别要求相同的装备。");
        }
        Item hammer = cash.getItem(source);
        if (hammer == null || hammer.getItemId() != id || hammer.getItemType() != 2
                || !(gear.getItem(first) instanceof Equip skin) || !(gear.getItem(second) instanceof Equip target)
                || skin == target || skin.getItemId() != firstId || target.getItemId() != secondId) {
            return Result.reject("原格中的铁砧或装备已变动，请重新选择。");
        }
        int priorSkin = skin.getAnvilItemId();
        int appearance = priorSkin == 0 ? firstId : priorSkin;
        int priorTarget = target.getAnvilItemId();
        if (!compatible(id, appearance, secondId) || !normal(info, firstId) || !normal(info, secondId)
                || (appearance != firstId && !normal(info, appearance))) {
            return Result.reject("外观、装备类型或模板不符，不能对现金装备使用铁砧。");
        }
        if (!info.itemExists(id) || !info.itemExists(GIFT)) return Result.reject("铁砧或匠人的礼物资料未就绪。");
        short giftSlot = use.getNextFreeSlot();
        if (giftSlot < 1) return Result.reject("消耗栏需要一个空格领取匠人的礼物。");
        boolean unique = info.isPickupRestricted(GIFT);
        var payment = InventoryTransfer.remove(cash, hammer, (short) 1);
        var sacrifice = InventoryTransfer.remove(gear, skin, (short) 1);
        Item reward = new Item(GIFT, giftSlot, (short) 1);
        var gift = InventoryTransfer.receive(List.of(new DropCapacity.Placement(use, giftSlot, null, reward, (short) 1)));
        if (payment == null || sacrifice == null || gift == null) return Result.reject("材料不足，未使用铁砧。");

        // 三次 apply 都使用原格快照和 tryLock。最内层验证全部通过才改外观，任一拒绝不执行外层扣减。
        // 与普通合成一样只在背包锁内修改内存，通知和存档由锁外调用方执行。
        boolean done = sacrifice.apply(() -> payment.apply(() -> gift.apply(() -> {
            long now = System.currentTimeMillis();
            if (gear.getItem(second) != target || target.getPosition() != second || target.getQuantity() != 1
                    || skin.getPosition() != first || skin.getQuantity() != 1 || hammer.getPosition() != source
                    || skin.getAnvilItemId() != priorSkin || target.getAnvilItemId() != priorTarget
                    || !usable(skin, now) || !usable(target, now) || !usable(hammer, now)
                    || (unique && use.findById(GIFT) != null)) return false;
            target.setAnvilItemId(appearance);
            return true;
        })));
        return done ? new Result(null, target, payment, sacrifice, gift)
                : Result.reject("背包变动、物品锁定或已过期，请检查装备和消耗栏。");
    }

    static boolean usable(Item item, long now) {
        return item.getQuantity() > 0 && (item.getFlag() & ItemConstants.LOCK) == 0
                && (item.getExpiration() == -1 || item.getExpiration() > now);
    }

    private static boolean normal(ItemInformationProvider info, int id) {
        var stats = info.getEquipStats(id);
        return stats != null && stats.getOrDefault("cash", 0) == 0;
    }

    static boolean compatible(int hammer, int skin, int target) {
        int part = skin / 10000;
        if (part != target / 10000) return false;
        if (hammer == 5062402) return part == 114;
        if (hammer != 5062400 && hammer != 5062403) return false;
        if (ItemId.getGender(skin) != ItemId.getGender(target)) return false;
        // 神之子的 156、157，时装武器 170 及未支持的部位均不在其中。
        return part >= 100 && part <= 102 || part >= 104 && part <= 110
                || part >= 121 && part <= 134 || part >= 136 && part <= 138
                || part >= 140 && part <= 149 || part >= 152 && part <= 155
                || part == 158 || part == 159;
    }
}
