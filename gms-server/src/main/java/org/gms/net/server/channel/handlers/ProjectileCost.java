package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ModifyInventory;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.constants.id.ItemId;
import org.gms.constants.inventory.ItemConstants;
import org.gms.server.ItemInformationProvider;
import org.gms.server.StatEffect;
import org.gms.util.PacketCreator;

import java.util.List;

/** 仅结算实际选中的弹药。延后付费时原格可能已经更换物品。 */
record ProjectileCost(Item selected, short slot, short quantity) {
    boolean available(Character player) {
        return selected != null && slot > 0 && quantity >= 0 && player.getInventory(InventoryType.USE).getItem(slot) == selected
                && selected.getPosition() == slot && selected.getQuantity() >= quantity;
    }

    private short capacity(Client client) {
        return selected != null && selected.getItemId() == ItemId.BALANCED_FURY
                ? ItemInformationProvider.getInstance().getSlotMax(client, ItemId.BALANCED_FURY) : 0;
    }

    private short debit(short capacity) {
        short current = selected.getQuantity();
        // 背包按旧数量减 debit 更新，补至上限时只补差额。
        return current - quantity <= 10 && capacity > 0 && capacity >= current
                ? (short) (current - capacity) : quantity;
    }

    boolean pay(Character player, StatEffect effect) {
        var client = player.getClient();
        var inventory = player.getInventory(InventoryType.USE);
        // 计算容量可能查询技能和物品数据，不能放在角色或背包锁内。
        short capacity = capacity(client);
        if (!effect.applyWithProjectile(player, () -> {
            if (!inventory.tryLockInventory()) return false;
            try {
                if (client.getPlayer() != player || !available(player)) return false;
                inventory.removeItem(slot, debit(capacity), ItemConstants.isRechargeable(selected.getItemId()));
                return true;
            } finally {
                inventory.unlockInventory();
            }
        })) return false;
        announce(player, client, inventory);
        return true;
    }

    private void announce(Character player, Client client, Inventory inventory) {
        // 支付完成并释放角色锁后才通知。若已换格，按弹药的新位置回显，不覆盖后来占用原格的物品。
        inventory.lockInventory();
        try {
            if (client.getPlayer() != player) return;
            var current = inventory.getItem(selected.getPosition());
            if (current == selected) {
                client.sendPacket(PacketCreator.modifyInventory(false, List.of(new ModifyInventory(1, selected))));
            } else if (current == null && selected.getQuantity() == 0) {
                client.sendPacket(PacketCreator.modifyInventory(false, List.of(new ModifyInventory(3, selected))));
            }
        } finally {
            inventory.unlockInventory();
        }
    }

    boolean consume(Character player) {
        var client = player.getClient();
        short capacity = capacity(client);
        var inventory = player.getInventory(InventoryType.USE);
        inventory.lockInventory();
        try {
            if (!available(player)) return false;
            if (client.getPlayer() != player) return false;
            InventoryManipulator.removeFromSlot(client, InventoryType.USE, slot, debit(capacity), false, true);
            return true;
        } finally {
            inventory.unlockInventory();
        }
    }
}
