package org.gms.client.inventory.manipulator;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.TradeOffer;
import org.gms.constants.inventory.ItemConstants;
import org.gms.server.ItemInformationProvider;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** 按背包格依次试放，既不改原物也不向客户端发包。调用方需锁住涉及的背包直到执行完成。 */
public final class DropCapacity {
    private DropCapacity() {
    }

    /** 单件 addFromDrop 的前置检查。传入完成 Karma 转换后的最终物品。 */
    public static boolean canAccept(Client c, Item item) {
        return item != null && plan(c, List.of(item), true) != null;
    }

    /** 仓库/寄存按计划直接落格，允许不同有效期或赠言各占一格。失败返回 null。 */
    public static List<Placement> plan(Client c, Collection<Item> items) {
        return plan(c, items, false);
    }

    private static List<Placement> plan(Client c, Collection<Item> items, boolean useAddFromDrop) {
        return plan(c, items, useAddFromDrop, List.of(), false);
    }

    /** 先在快照中移出本方报价，再试放对方的物品。支持两个满包互换。 */
    public static List<Placement> exchange(Client c, Collection<Item> incoming, List<TradeOffer> outgoing) {
        return plan(c, incoming, false, outgoing, true);
    }

    private static List<Placement> plan(Client c, Collection<Item> items, boolean useAddFromDrop, List<TradeOffer> outgoing, boolean exchange) {
        Character chr = c.getPlayer();
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        Map<InventoryType, Bag> bags = new EnumMap<>(InventoryType.class);
        for (TradeOffer offer : outgoing) {
            Inventory inv = offer.inventory();
            if (inv != chr.getInventory(inv.getType()) || !offer.current()) return null;
            Bag bag = bags.computeIfAbsent(inv.getType(), key -> new Bag(inv, exchange));
            if (!bag.withdraw(offer.slot(), offer.item().getQuantity())) return null;
        }
        Set<Integer> restricted = new HashSet<>();
        for (Item item : items) {
            int id = item.getItemId();
            InventoryType type = item.getInventoryType();
            if (type.getType() < 1 || type.getType() > 5) return null;
            if (ii.isPickupRestricted(id)) {
                Bag changed = bags.get(type);
                boolean owned = changed == null || outgoing.isEmpty() ? chr.haveItemWithId(id, true)
                        : changed.contains(id) || chr.getInventory(InventoryType.EQUIPPED).findById(id) != null;
                if (owned || !restricted.add(id)) return null;
            }
            boolean equip = type == InventoryType.EQUIP;
            boolean whole = equip || ItemConstants.isRechargeable(id) || item.getPetId() != -1;
            if ((equip || item.getPetId() != -1) && item.getQuantity() != 1) return null;
            int limit = whole ? item.getQuantity() : ii.getSlotMax(c, id);
            Bag bag = bags.computeIfAbsent(type, key -> new Bag(chr.getInventory(key), exchange));
            if (!bag.reserve(item, limit, whole, useAddFromDrop)) return null;
        }
        List<Placement> result = new ArrayList<>();
        for (Bag bag : bags.values()) bag.collect(result);
        return result;
    }

    /** source 为空表示删除。previous 非空时，source 与其相同表示改数量，不同表示整格替换。 */
    public record Placement(Inventory inventory, short slot, Item previous, Item source, short quantity, short initial) {
        public Placement(Inventory inventory, short slot, Item previous, Item source, short quantity) {
            this(inventory, slot, previous, source, quantity, previous == null ? 0 : previous.getQuantity());
        }
    }

    static final class Bag {
        private final Inventory inventory;
        private final Item[] original;
        private final Item[] slots;
        private final short[] counts;
        private final short[] initial;
        private int free;
        private final boolean preserveSerial;

        Bag(Inventory inv) {
            this(inv, false);
        }

        Bag(Inventory inv, boolean preserveSerial) {
            this.preserveSerial = preserveSerial;
            inventory = inv;
            int limit = inv.getSlotLimit();
            original = new Item[limit + 1];
            counts = new short[limit + 1];
            free = limit;
            for (Item item : inv.list()) {
                int at = item.getPosition();
                if (at > 0 && at <= limit) {
                    original[at] = item;
                    counts[at] = item.getQuantity();
                }
                free--;
            }
            slots = original.clone();
            initial = counts.clone();
        }

        boolean contains(int id) {
            for (Item item : slots) if (item != null && item.getItemId() == id) return true;
            return false;
        }

        boolean withdraw(short pos, short amount) {
            if (amount <= 0 || counts[pos] < amount || counts[pos] != initial[pos]) return false;
            counts[pos] -= amount;
            if (counts[pos] == 0) {
                slots[pos] = null;
                free++;
            }
            return true;
        }

        boolean reserve(Item incoming, int limit, boolean whole, boolean useAddFromDrop) {
            int left = incoming.getQuantity();
            if (left <= 0 || limit <= 0 || incoming.getOwner() == null) return false;
            if (!whole) {
                for (int pos = 1; pos < slots.length && left > 0; pos++) {
                    Item existing = slots[pos];
                    if (existing == null || existing.getItemId() != incoming.getItemId()
                            || counts[pos] >= limit || existing.getFlag() != incoming.getFlag()
                            || !incoming.getOwner().equals(existing.getOwner())) continue;
                    if (preserveSerial && existing.getSN() != incoming.getSN()) continue;
                    if (existing.getPetId() != -1 || existing.getExpiration() != incoming.getExpiration()
                            || !Objects.equals(existing.getGiftFrom(), incoming.getGiftFrom())) {
                        // 原 addFromDrop 会合进有效期不同的格，不能仅把它当成空格需求继续放行。
                        if (useAddFromDrop) return false;
                        continue;
                    }
                    int n = Math.min(left, limit - counts[pos]);
                    counts[pos] += (short) n;
                    left -= n;
                }
            }
            for (int pos = 1; pos < slots.length && left > 0 && free > 0; pos++) {
                if (slots[pos] != null) continue;
                slots[pos] = incoming;
                counts[pos] = (short) Math.min(limit, left);
                left -= counts[pos];
                free--;
            }
            return left == 0;
        }

        void collect(List<Placement> changes) {
            for (int pos = 1; pos < slots.length; pos++) {
                if (original[pos] != slots[pos] || initial[pos] != counts[pos]) {
                    changes.add(new Placement(inventory, (short) pos, original[pos], slots[pos], counts[pos], initial[pos]));
                }
            }
        }
    }
}
