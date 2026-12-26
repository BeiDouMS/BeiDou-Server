package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.constants.id.ItemId;
import org.gms.server.ItemInformationProvider;

/** 仅结算实际选中的弹药。延后付费时原格可能已经更换物品。 */
record ProjectileCost(Item selected, short slot, short quantity) {
    boolean available(Character player) {
        return slot > 0 && quantity >= 0 && player.getInventory(InventoryType.USE).getItem(slot) == selected
                && selected.getPosition() == slot && selected.getQuantity() >= quantity;
    }

    boolean consume(Character player) {
        var inventory = player.getInventory(InventoryType.USE);
        inventory.lockInventory();
        try {
            if (!available(player)) return false;
            var client = player.getClient();
            if (client.getPlayer() != player) return false;
            short debit = quantity;
            if (selected.getItemId() == ItemId.BALANCED_FURY && selected.getQuantity() - quantity <= 10) {
                short capacity = ItemInformationProvider.getInstance().getSlotMax(client, ItemId.BALANCED_FURY);
                // 背包按旧数量减 debit 更新，补至上限时只补差额。
                if (capacity > 0 && capacity >= selected.getQuantity()) {
                    debit = (short) (selected.getQuantity() - capacity);
                }
            }
            InventoryManipulator.removeFromSlot(client, InventoryType.USE, slot, debit, false, true);
            return true;
        } finally {
            inventory.unlockInventory();
        }
    }
}
