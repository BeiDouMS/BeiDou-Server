package org.gms.server;

import org.gms.client.Character;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ModifyInventory;
import org.gms.constants.inventory.ItemConstants;
import org.gms.util.PacketCreator;
import org.gms.util.Randomizer;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** 每角色收藏。v1 的数组顺序属于存盘格式，不可重新排序。19 个计数最多 119 字节。 */
public final class SoulCollection {
    private SoulCollection() {}
    static final short AREA = -28209;
    private static final String PREFIX = "s282v1:";
    private static final int LIMIT = 99999;
    public record Pool(int fragment, int first, int rare) {
        int roll(int ix) {
            if (ix < 0 || ix > 8) throw new IllegalArgumentException();
            return ix == 8 ? rare : first + ix;
        }
    }
    private static final List<Pool> POOLS = List.of(
            new Pool(2432578, 2591324, 2591332),
            new Pool(2432577, 2591315, 2591323),
            new Pool(2432579, 2591333, 2591341),
            new Pool(2432576, 2591306, 2591314),
            new Pool(2432575, 2591297, 2591305),
            new Pool(2431660, 2591045, 2591085),
            new Pool(2431710, 2591155, 2591163),
            new Pool(2431662, 2591065, 2591086),
            new Pool(2433446, 2591383, 2591391),
            new Pool(2431753, 2591194, 2591202),
            new Pool(2433515, 2591392, 2591400),
            new Pool(2431896, 2591225, 2591233),
            new Pool(2431661, 2591055, 2591087),
            new Pool(2433591, 2591401, 2591409),
            new Pool(2433592, 2591410, 2591418),
            new Pool(2431964, 2591256, 2591264),
            new Pool(2431711, 2591075, 2591088),
            new Pool(2433593, 2591419, 2591427),
            new Pool(2432138, 2591288, 2591296));

    public static List<Pool> pools() { return POOLS; }
    private static int index(int id) {
        for (int i = 0; i < POOLS.size(); ++i) if (POOLS.get(i).fragment() == id) return i;
        return -1;
    }
    public static boolean supports(int id) { return id / 10000 == 243 && index(id) >= 0; }

    static int[] decode(String text) {
        if (text == null) return new int[POOLS.size()];
        if (!text.startsWith(PREFIX)) return null;
        String[] items = text.substring(PREFIX.length()).split(",", -1);
        if (items.length != POOLS.size()) return null;
        int[] counts = new int[items.length];
        for (int i = 0; i < counts.length; i++) {
            if (!items[i].matches("[0-9]{1,5}")) return null;
            counts[i] = Integer.parseInt(items[i]);
        }
        return counts;
    }
    static String encode(int[] values) {
        return PREFIX + Arrays.stream(values).mapToObj(Integer::toString).collect(Collectors.joining(","));
    }

    public static int count(Character chr, int id) {
        synchronized (chr) {
            int[] counts = decode(chr.getAreaInfos().get(AREA));
            int ix = index(id);
            return ix < 0 || counts == null ? -1 : counts[ix];
        }
    }

    /** 明确提交才入册。没有提交的实物仍可投入 2048406 融合机。 */
    public static int deposit(Character chr, short slot, int id) {
        if (!supports(id) || slot <= 0) return -1;
        var bag = chr.getInventory(InventoryType.USE);
        int result;
        ModifyInventory delta;
        synchronized (chr) {
            bag.lockInventory();
            try {
                var item = bag.getItem(slot);
                var counts = decode(chr.getAreaInfos().get(AREA));
                int ix = index(id);
                if (!chr.isAlive() || counts == null || counts[ix] >= LIMIT || item == null
                        || item.getPosition() != slot || item.getItemId() != id || item.getQuantity() <= 0
                        || item.getItemType() != 2 || item.getPetId() != -1 || (item.getFlag() & ItemConstants.LOCK) != 0
                        || item.getExpiration() != -1 && item.getExpiration() <= System.currentTimeMillis()) return -1;
                result = ++counts[ix];
                bag.removeItem(slot, (short) 1, false);
                delta = new ModifyInventory(item.getQuantity() == 0 ? 3 : 1, item);
                chr.getAreaInfos().put(AREA, encode(counts));
            } finally {
                bag.unlockInventory();
            }
        }
        chr.sendPacket(PacketCreator.modifyInventory(true, List.of(delta)));
        return result;
    }

    /** 只有确认时的余额未变才执行。随机结果由服务端选择，背包不足或目录缺项不扣碎片。 */
    public static int redeem(Character chr, int id, int expected) {
        int ix = index(id);
        if (ix < 0 || expected < 10) return 0;
        int reward = POOLS.get(ix).roll(Randomizer.nextInt(9));
        var info = ItemInformationProvider.getInstance();
        if (SoulRules.marble(reward) == null || !info.itemExists(reward)) return 0;
        boolean unique = info.isPickupRestricted(reward);
        var bag = chr.getInventory(InventoryType.USE);
        Item result;
        synchronized (chr) {
            if (!chr.isAlive()) return 0;
            bag.lockInventory();
            try {
                result = exchange(bag, chr.getAreaInfos(), id, expected, reward, unique);
            } finally {
                bag.unlockInventory();
            }
        }
        if (result == null) return 0;
        chr.sendPacket(PacketCreator.modifyInventory(true, List.of(new ModifyInventory(0, result))));
        chr.saveCharToDB();
        return reward;
    }

    static Item exchange(Inventory bag, Map<Short, String> areas, int id, int expected, int reward, boolean unique) {
        int ix = index(id);
        int[] counts = decode(areas.get(AREA));
        if (ix < 0 || counts == null || counts[ix] != expected || expected < 10) return null;
        Pool pool = POOLS.get(ix);
        if (reward != pool.rare() && (reward < pool.first() || reward > pool.first()+7)) return null;
        short empty = 0;
        for (short slot = 1; slot <= bag.getSlotLimit(); slot++) {
            Item current = bag.getItem(slot);
            if (current == null && empty == 0) empty = slot;
            if (unique && current != null && current.getItemId() == reward) return null;
        }
        if (empty == 0) return null;
        Item result = new Item(reward, empty, (short) 1);
        result.setFlag(ItemConstants.UNTRADEABLE);
        counts[ix] -= 10;
        bag.addItemAt(empty, result);
        areas.put(AREA, encode(counts));
        return result;
    }
}
