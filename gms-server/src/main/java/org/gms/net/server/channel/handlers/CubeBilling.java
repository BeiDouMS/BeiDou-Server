package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.OutPacket;
import org.gms.net.server.channel.handlers.EnhanceHandler.CubeKey;
import org.gms.net.server.channel.handlers.EnhanceHandler.CubeState;

import java.lang.ref.WeakReference;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.IntPredicate;

/** 报价只读。确认时再次核对装备、魔方和价格，扣费过程不发包。由调用者持有 Client 锁。 */
final class CubeBilling {
    static final byte ACTION = 25;
    static final int ESSENCE = 4009453;
    private static final Map<Client, Session> SESSIONS = Collections.synchronizedMap(new WeakHashMap<>());

    private CubeBilling() {}

    record Price(int meso, boolean essence) {}

    // 197 ItemConstants.getCubeNeedMeso / Equip.resetPotential。S9 没有洞察等级，按未减免计价。
    static Price price(int id, int level) {
        if (level < 0 || level > 10000) return null;
        int factor = level >= 120 ? 20 : level >= 70 ? 5 : level >= 30 ? 1 : 0;
        int fee = factor * level * level;
        return switch (id) {
            case 5062000 -> new Price(0, true);
            case 5062002 -> new Price(0, false);
            case 5062009, 5062010, 5062500 -> new Price(fee, true);
            case 5062090, 5062501, 5062502, 5062503 -> new Price(fee, false);
            default -> null;
        };
    }

    static Session session(Client client) {
        return SESSIONS.computeIfAbsent(client, ignored -> new Session());
    }

    private record Quote(CubeKey key, WeakReference<Equip> target, WeakReference<Item> cube,
                         CubeState state, Price price) {}
    record Receipt(Price price, InventoryTransfer essence) {
        void notifyPlayer(Character player) {
            if (essence != null) essence.notifyPlayer(player);
            if (price.meso() > 0) player.notifyEnhancementBalance();
        }
    }

    static final class Session {
        private final BitSet spent = new BitSet();
        private Quote quote;

        Price offer(CubeKey key, Inventory equips, Inventory cash, int level) {
            Price price = price(key.cashId(), level);
            if (price == null || key.token() <= 0 || spent.get(key.token())
                    || EnhanceHandler.cubeTier(key.action(), key.cashId()) == null
                    || equips.getType() != InventoryType.EQUIP || cash.getType() != InventoryType.CASH
                    || key.equipSlot() <= 0 || key.equipSlot() > equips.getSlotLimit()
                    || key.cashSlot() <= 0 || key.cashSlot() > cash.getSlotLimit()) return null;
            if (!(equips.getItem(key.equipSlot()) instanceof Equip target) || target.getQuantity() != 1
                    || target.getPosition() != key.equipSlot() || expired(target)
                    || !EnhanceHandler.canReroll(target, key.cashId())) return null;
            Item cube = cash.getItem(key.cashSlot());
            if (cube == null || cube.getItemId() != key.cashId() || cube.getPosition() != key.cashSlot()
                    || cube.getItemType() != 2 || cube.getQuantity() <= 0 || locked(cube) || expired(cube)) return null;
            quote = new Quote(key, new WeakReference<>(target), new WeakReference<>(cube), CubeState.of(target), price);
            return price;
        }

        // 在 withMaterial 的装备、现金背包锁内调用。先生成快照，材料与余额均满足才能写装备。
        Receipt pay(CubeKey key, Equip target, Item cube, int level, Inventory etc, BooleanSupplier roll, IntPredicate spend) {
            Quote q = quote;
            if (q == null || !q.key().equals(key) || q.target().get() != target || q.cube().get() != cube
                    || target == null || cube == null || spent.get(key.token()) || expired(target) || expired(cube)
                    || locked(cube) || !EnhanceHandler.canReroll(target, key.cashId())
                    || !q.state().equals(CubeState.of(target)) || !q.price().equals(price(key.cashId(), level))) return null;
            Price due = q.price();
            BooleanSupplier commit = () -> roll.getAsBoolean() && (due.meso() == 0 || spend.test(due.meso()));
            InventoryTransfer[] charge = new InventoryTransfer[1];
            if (due.essence()) {
                if (etc == null || etc.getType() != InventoryType.ETC
                        || !InventoryTransfer.withLocks(List.of(etc), () -> {
                    for (Item item : etc.list()) {
                        if (item.getItemId() != ESSENCE || item.getQuantity() < 1 || expired(item)
                                || locked(item) || item.getItemType() != 2 || item.getPosition() <= 0
                                || item.getPosition() > etc.getSlotLimit() || etc.getItem(item.getPosition()) != item) continue;
                        charge[0] = InventoryTransfer.remove(etc, item, (short) 1);
                        return charge[0] != null && charge[0].apply(commit);
                    }
                    return false;
                })) return null;
            } else if (!commit.getAsBoolean()) return null;
            spent.set(key.token());
            quote = null;
            return new Receipt(due, charge[0]);
        }
    }

    private static boolean locked(Item item) {
        return (item.getFlag() & ItemConstants.LOCK) != 0;
    }

    private static boolean expired(Item item) {
        return item.getExpiration() != -1 && item.getExpiration() <= System.currentTimeMillis();
    }

    static void handle(Client c, Character chr, CubeKey key) {
        Inventory equips = chr.getInventory(InventoryType.EQUIP);
        Inventory cash = chr.getInventory(InventoryType.CASH);
        Price[] result = new Price[1];
        InventoryTransfer.withLocks(List.of(equips, cash), () -> {
            if (equips.getItem(key.equipSlot()) instanceof Equip e) {
                result[0] = session(c).offer(key, equips, cash, CubeUse.req(e));
            }
            return result[0] != null;
        });
        c.sendPacket(packet(key, result[0]));
    }

    static OutPacket packet(CubeKey key, Price price) {
        boolean essence = price != null && price.essence();
        var out = OutPacket.create(SendOpcode.ENHANCE_RESULT);
        out.writeByte(ACTION);
        out.writeByte(price == null ? 0 : 1);
        out.writeShort(key.equipSlot());
        out.writeShort(key.token());
        out.writeByte(key.action());
        out.writeShort(key.cashSlot());
        out.writeInt(key.cashId());
        out.writeInt(price == null ? 0 : price.meso());
        out.writeInt(essence ? ESSENCE : 0);
        out.writeShort(essence ? 1 : 0);
        return out;
    }
}
