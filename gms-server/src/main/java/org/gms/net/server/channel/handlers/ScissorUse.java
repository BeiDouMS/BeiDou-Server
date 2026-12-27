package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.FlameTrade;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.manipulator.KarmaManipulator;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.packet.InPacket;
import org.gms.server.ItemInformationProvider;

import java.util.List;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;

/** 5520000 / 5520001。装备新包附带确认时的目标 ID，旧 8 字节请求仅兼容原生剪刀目标。 */
final class ScissorUse {
    private ScissorUse() {}

    record Result(Item target, InventoryTransfer payment) {}

    static Result apply(InPacket p, short position, int id, Inventory cash, Function<InventoryType, Inventory> bags,
                        IntUnaryOperator tradeAvailable, long now) {
        if ((id != 5520000 && id != 5520001) || cash.getType() != InventoryType.CASH
                || position < 1 || position > cash.getSlotLimit()
                || (p.available() != 12 && p.available() != 8)) return null;
        int type = p.readInt();
        int slot = p.readInt();
        boolean confirmed = p.available() == 4;
        int expected = confirmed ? p.readInt() : 0;
        if (type < 1 || type > 4 || (confirmed && (type != 1 || expected <= 0))) return null;
        Inventory bag = bags.apply(InventoryType.getByType((byte) type));
        if (bag == null || bag.getType().getType() != type || slot < 1 || slot > bag.getSlotLimit()) return null;
        Item target = bag.getItem((short) slot);
        Item scissors = cash.getItem(position);
        if (target == null || scissors == null || scissors.getItemId() != id || scissors.getItemType() != 2
                || (confirmed && target.getItemId() != expected) || (type == 1) != (target instanceof Equip)) return null;
        InventoryTransfer cost = InventoryTransfer.remove(cash, scissors, (short) 1);
        if (cost == null) return null;
        boolean ok = InventoryTransfer.withLocks(List.of(bag, cash), () -> cost.apply(() -> {
            if (bag.getItem((short) slot) != target || target.getPosition() != slot || target.getQuantity() != 1
                    || cash.getItem(position) != scissors || scissors.getPosition() != position
                    || (scissors.getFlag() & ItemConstants.LOCK) != 0
                    || expired(target, now) || expired(scissors, now) || KarmaManipulator.hasKarmaFlag(target)
                    || (target.getFlag() & (ItemConstants.LOCK | ItemConstants.SANDBOX | ItemConstants.ACCOUNT_SHARING
                            | ItemConstants.MERGE_UNTRADEABLE)) != 0) return false;
            if (target instanceof Equip equip && FlameTrade.remaining(equip) >= 0) {
                return confirmed && FlameTrade.cut(equip);
            }
            int kind = tradeAvailable.applyAsInt(target.getItemId());
            // 197 普通装备分剪刀种类。原生非装备对两种模板均允许使用任一种剪刀。
            if (target instanceof Equip ? kind != (id == 5520000 ? 1 : 2) : kind != 1 && kind != 2) return false;
            KarmaManipulator.setKarmaFlag(target);
            return true;
        }));
        return ok ? new Result(target, cost) : null;
    }

    private static boolean expired(Item item, long now) {
        return item.getExpiration() != -1 && item.getExpiration() <= now;
    }

    static void handle(Client c, Character player, InPacket p, short position, int id, long now) {
        if (!c.tryacquireClient()) {
            c.enableActions();
            return;
        }
        try {
            Result result = c.getPlayer() == player && player.isAlive()
                    ? apply(p, position, id, player.getInventory(InventoryType.CASH), player::getInventory,
                            ItemInformationProvider.getInstance()::getTradeAvailable, now) : null;
            if (result == null) {
                player.dropMessage(1, "无法使用剪刀，请确认装备、绑定状态和剩余次数。");
                return;
            }
            EnhanceHandler.persistInventory(player, (byte) 0x4F);
            result.payment().notifyPlayer(player);
            player.forceUpdateItem(result.target());
        } finally {
            c.releaseClient();
            c.enableActions();
        }
    }
}
