package org.gms.net.server.channel.handlers;

import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.constants.id.ItemId;
import org.gms.net.packet.InPacket;
import org.gms.server.ItemInformationProvider;

import java.util.Map;

/** 仅处理 0x4F 的实物金锤。返回成功时两格变更均已生效，出锁后再通知客户端。 */
record ViciousHammer(Equip target, int used, InventoryTransfer payment) {
    private static final int SECOND_HAMMER = 5570001;

    static ViciousHammer apply(InPacket body, short cashSlot, int hammerId, Inventory cash,
                               Inventory equips, ItemInformationProvider provider, long now) {
        if ((hammerId != ItemId.VICIOUS_HAMMER && hammerId != SECOND_HAMMER)
                || body.available() != 3 * Integer.BYTES
                || cashSlot <= 0 || cashSlot > cash.getSlotLimit()) {
            return null;
        }
        body.readInt(); // 083 保留位
        int slot = body.readInt();
        int expectedId = body.readInt(); // 老客户端为 0，新客户端带入拖拽时的装备 ID
        if (slot <= 0 || slot > equips.getSlotLimit() || expectedId < 0) {
            return null;
        }

        Item hammer = cash.getItem(cashSlot);
        if (hammer == null || hammer.getItemId() != hammerId || hammer.getPosition() != cashSlot
                || hammer.getItemType() != 2 || hammer.getQuantity() < 1) {
            return null;
        }
        short equipSlot = (short) slot;
        if (!(equips.getItem(equipSlot) instanceof Equip equip)
                || equip.getInventoryType() != InventoryType.EQUIP
                || (expectedId != 0 && equip.getItemId() != expectedId)) {
            return null;
        }
        // 只看模板能否砸卷，装备当前剩余 0 格仍可追加。
        Map<String, Integer> stats = provider.getEquipStats(equip.getItemId());
        if (stats == null || stats.getOrDefault("cash", 0) != 0 || stats.getOrDefault("tuc", 0) <= 0) {
            return null;
        }

        InventoryTransfer cost = InventoryTransfer.remove(cash, hammer, (short) 1);
        if (cost == null) {
            return null;
        }
        // EQUIP 在前，InventoryTransfer.tryLock(CASH) 在后。两格未换人且数量仍足够才落位。
        equips.lockInventory();
        try {
            boolean accepted = cost.apply(() -> {
                if (cash.getItem(cashSlot) != hammer || hammer.getPosition() != cashSlot
                        || equips.getItem(equipSlot) != equip || equip.getPosition() != equipSlot
                        || equip.getQuantity() != 1 || expired(hammer, now) || expired(equip, now)
                        || equip.getVicious() < 0 || equip.getVicious() >= 2
                        || equip.getUpgradeSlots() < 0 || equip.getUpgradeSlots() == Byte.MAX_VALUE) {
                    return false;
                }
                equip.setVicious(equip.getVicious() + 1);
                equip.setUpgradeSlots(equip.getUpgradeSlots() + 1);
                return true;
            });
            return accepted ? new ViciousHammer(equip, equip.getVicious(), cost) : null;
        } finally {
            equips.unlockInventory();
        }
    }

    private static boolean expired(Item item, long now) {
        return item.getExpiration() != -1 && item.getExpiration() <= now;
    }
}
