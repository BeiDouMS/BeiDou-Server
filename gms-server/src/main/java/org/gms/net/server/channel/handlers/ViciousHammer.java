package org.gms.net.server.channel.handlers;

import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.constants.id.ItemId;
import org.gms.net.packet.InPacket;
import org.gms.server.ItemInformationProvider;
import org.gms.util.Randomizer;

import java.util.Map;
import java.util.function.IntUnaryOperator;

/** 现金金锤 0x4F。null 为未扣费的拒绝，合法尝试一定扣一枚，只有成功才改装备。 */
record ViciousHammer(Equip target, int used, InventoryTransfer payment) {
    private static final int SUCCESS_PERCENT = 70; // 192 现金道具 5570000
    private static final int FAILED_ATTEMPT = -1; // 0x39 回执区分已消耗的失败与 0x3D 拒绝

    static ViciousHammer apply(InPacket body, short cashSlot, int hammerId, Inventory cash,
                               Inventory equips, ItemInformationProvider provider, long now) {
        return apply(body, cashSlot, hammerId, cash, equips, provider, now, Randomizer::nextInt);
    }

    static ViciousHammer apply(InPacket body, short cashSlot, int hammerId, Inventory cash,
                               Inventory equips, ItemInformationProvider provider, long now,
                               IntUnaryOperator nextInt) {
        if (hammerId != ItemId.VICIOUS_HAMMER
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
                || !canHammer(equip.getItemId())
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
            int before = equip.getVicious();
            boolean accepted = cost.apply(() -> {
                if (cash.getItem(cashSlot) != hammer || hammer.getPosition() != cashSlot
                        || equips.getItem(equipSlot) != equip || equip.getPosition() != equipSlot
                        || equip.getQuantity() != 1 || expired(hammer, now) || expired(equip, now)
                        || equip.getVicious() < 0 || equip.getVicious() >= 2
                        || equip.getUpgradeSlots() < 0 || equip.getUpgradeSlots() == Byte.MAX_VALUE) {
                    return false;
                }
                if (nextInt.applyAsInt(100) < SUCCESS_PERCENT) {
                    equip.setVicious(before + 1);
                    equip.setUpgradeSlots(equip.getUpgradeSlots() + 1);
                }
                return true;
            });
            if (!accepted) return null;
            int used = equip.getVicious() == before ? FAILED_ATTEMPT : equip.getVicious();
            return new ViciousHammer(equip, used, cost);
        } finally {
            equips.unlockInventory();
        }
    }

    boolean succeeded() {
        return used != FAILED_ATTEMPT;
    }

    // 197 ItemConstants.canHammer / canScroll。不能给黑龙项链或禁止砸卷的装备额外开格。
    private static boolean canHammer(int id) {
        if (id == 1122000 || id == 1122076 || id / 100000 == 19) return false;
        if (id / 100000 != 16) return true;
        return id / 1000 == 1672 && (id < 1672030 || id > 1672032);
    }

    private static boolean expired(Item item, long now) {
        return item.getExpiration() != -1 && item.getExpiration() <= now;
    }
}
