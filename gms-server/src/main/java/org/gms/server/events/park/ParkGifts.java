package org.gms.server.events.park;

import org.gms.client.inventory.Item;
import org.gms.server.ItemInformationProvider;
import org.gms.util.RuntimePaths;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntUnaryOperator;
import java.util.function.Predicate;

import static org.gms.server.events.park.ParkCourse.FIRST_BOX;

/** Weighted entries, not distinct prizes. Saturday draws twice with replacement. */
final class ParkGifts {
    private static final int COIN = 4310020;
    private static final List<List<Integer>> POOLS = List.of(
            List.of(2432970),
            List.of(4440300, 4441300, 4442300, 4443300),
            List.of(2430683, 2614081),
            List.of(2022799, 2022798, 2022797, 2022796, 2022795, 2022794, 2435052, 2435052),
            List.of(2432970),
            List.of(2435738),
            List.of(2450056, 2435738, 2435738, 2432970, 2432970, 2022799, 2022798, 2022797, 2022796,
                    2022795, 2022794, 2435052, 2435052, 2430683, 2614081, 4440300, 4441300, 4442300, 4443300));

    private ParkGifts() {}

    static Set<Integer> required(int item) {
        var ids = new HashSet<>(POOLS.get(item - FIRST_BOX));
        ids.add(COIN);
        ids.add(item);
        return Set.copyOf(ids);
    }

    static boolean ready(int item) {
        if (item < FIRST_BOX || item >= FIRST_BOX + 7) return false;
        var data = ItemInformationProvider.getInstance();
        for (int id : required(item)) {
            if (!data.itemExists(id)) return false;
            if (id / 10000 != 243) continue;
            var spec = data.getScriptedItemInfo(id);
            if (spec == null || spec.runOnPickup() || spec.getScript() == null
                    || !spec.getScript().matches("[a-zA-Z0-9_]+")
                    || id == item && (spec.getNpc() != 9010000 || !spec.getScript().equals("consume_" + id))
                    || !Files.isRegularFile(RuntimePaths.getScriptsHome().resolve("item/" + spec.getScript() + ".js")))
                return false;
        }
        return true;
    }

    static boolean ready() {
        for (int i = 0; i < 7; ++i) if (!ready(FIRST_BOX + i)) return false;
        return true;
    }

    static Item stack(int id, int quantity) {
        if (quantity < 1 || quantity > Short.MAX_VALUE) throw new IllegalArgumentException();
        return new Item(id, (short) 0, (short) quantity);
    }

    private static int maximum(int day) {
        return switch (day) {
            case 0, 4 -> 5;
            case 5 -> 2;
            case 6 -> 3;
            default -> 1;
        };
    }

    /**
     * Full bags must not turn a failed draw into a free reroll. Check the maximum
     * possible stack for every outcome, including both orders and duplicate prizes.
     * The original pool (with repeated weights) is unchanged for the actual draw.
     */
    static List<Item> prepare(int item, int level, Predicate<List<Item>> fits, IntUnaryOperator random) {
        int day = item - FIRST_BOX;
        var ids = Set.copyOf(POOLS.get(day));
        for (int id : ids) {
            var candidate = new ArrayList<Item>();
            if (level >= 30) candidate.add(stack(COIN, level / 30));
            candidate.add(stack(id, maximum(day)));
            if (day == 6) {
                for (int other : ids) {
                    candidate.add(stack(other, 2));
                    if (!fits.test(candidate)) return null;
                    candidate.removeLast();
                }
            } else if (!fits.test(candidate)) return null;
        }
        return draw(item, level, random);
    }

    static List<Item> draw(int item, int level, IntUnaryOperator random) {
        int day = item - FIRST_BOX;
        if (day < 0 || day >= POOLS.size()) throw new IllegalArgumentException();
        List<Integer> pool = POOLS.get(day);
        List<Item> result = new ArrayList<>();
        if (level >= 30) result.add(stack(COIN, level / 30));
        int first = pool.get(random.applyAsInt(pool.size()));
        int amount = day == 0 || day >= 5 ? 1 + random.applyAsInt(maximum(day)) : maximum(day);
        result.add(stack(first, amount));
        if (day == 6) result.add(stack(pool.get(random.applyAsInt(pool.size())), 1 + random.applyAsInt(2)));
        return result;
    }
}
