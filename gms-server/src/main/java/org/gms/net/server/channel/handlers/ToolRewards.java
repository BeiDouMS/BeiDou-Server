package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ModifyInventory;
import org.gms.server.ItemInformationProvider;
import org.gms.util.PacketCreator;
import org.gms.util.Randomizer;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;
import java.util.function.IntPredicate;

/** 混沌净化。所有候选都是 083 普通卷轴，统一要求有一格空位，不能用满包筛选结果。 */
final class ToolRewards {
    private ToolRewards() {}

    record Result(String error, int prize, List<ModifyInventory> changes) {}

    static String purify(Character chr, short tool, short box) {
        var info = ItemInformationProvider.getInstance();
        Result result = settle(chr.getInventory(InventoryType.CASH), tool, chr.getInventory(InventoryType.ETC),
                box, chr.getInventory(InventoryType.USE), info::itemExists, Randomizer::nextInt);
        if (result.error != null) return result.error;
        chr.sendPacket(PacketCreator.modifyInventory(true, result.changes));
        chr.message("净化混沌箱获得 " + info.getName(result.prize) + " ×1。");
        return null;
    }

    static Result settle(Inventory cash, short toolSlot, Inventory etc, short boxSlot,
                         Inventory use, IntPredicate exists, IntUnaryOperator roll) {
        int total = 0;
        int[][] pool = EnhanceConfig7.PURIFY_REWARDS;
        for (int[] entry : pool) {
            if (entry.length != 2 || (entry[0] / 10000 != 204 && entry[0] != 2340000) || !exists.test(entry[0])
                    || entry[1] <= 0 || entry[1] > Integer.MAX_VALUE - total)
                return new Result("混沌箱奖励资料未就绪。", 0, List.of());
            total += entry[1];
        }
        if (total <= 0 || cash.getType() != InventoryType.CASH || etc.getType() != InventoryType.ETC
                || use.getType() != InventoryType.USE || toolSlot <= 0 || boxSlot <= 0
                || toolSlot > cash.getSlotLimit() || boxSlot > etc.getSlotLimit()
                || !exists.test(EnhanceConfig7.PURIFY_STONE_ID) || !exists.test(EnhanceConfig7.PURIFY_BOX_ID))
            return new Result("请检查混沌箱与净化石。", 0, List.of());
        int bound = total;
        List<ModifyInventory> changes = new ArrayList<>(3);
        int[] prize = {0};
        boolean ok = InventoryTransfer.withLocks(List.of(cash, etc, use), () -> {
            Item stone = cash.getItem(toolSlot), box = etc.getItem(boxSlot);
            long now = System.currentTimeMillis();
            if (stone == null || stone.getItemId() != EnhanceConfig7.PURIFY_STONE_ID || stone.getPosition() != toolSlot
                    || box == null || box.getItemId() != EnhanceConfig7.PURIFY_BOX_ID || box.getPosition() != boxSlot
                    || !AnvilUse.usable(stone, now) || !AnvilUse.usable(box, now)) return false;
            short free = use.getNextFreeSlot();
            if (free < 1 || free > use.getSlotLimit() || use.getItem(free) != null) return false;
            int value = roll.applyAsInt(bound);
            if (value < 0 || value >= bound) return false;
            for (int[] row : pool) {
                if ((value -= row[1]) < 0) {
                    prize[0] = row[0];
                    break;
                }
            }
            if (prize[0] == 0) return false;
            Item earned = new Item(prize[0], free, (short) 1);
            take(cash, stone, changes);
            take(etc, box, changes);
            use.addItemAt(free, earned);
            changes.add(new ModifyInventory(0, earned));
            return true;
        });
        return ok ? new Result(null, prize[0], changes)
                : new Result("请确认两个原格可用，并在消耗栏保留一个空位。", 0, List.of());
    }

    private static void take(Inventory inv, Item item, List<ModifyInventory> changes) {
        inv.removeItem(item.getPosition(), (short) 1, false);
        changes.add(new ModifyInventory(item.getQuantity() == 0 ? 3 : 1, item));
    }
}
