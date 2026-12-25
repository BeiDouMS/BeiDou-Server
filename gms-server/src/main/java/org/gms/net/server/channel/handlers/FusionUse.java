package org.gms.net.server.channel.handlers;

import org.gms.dao.JdbcStatements;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ModifyInventory;
import org.gms.constants.inventory.ItemConstants;
import org.gms.server.ItemInformationProvider;
import org.gms.util.DatabaseConnection;
import org.gms.util.PacketCreator;
import org.gms.util.Randomizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;

/** 192 消耗栏 20484xx。融合机和两份材料均由玩家指定，不能自动挑选背包中的其他物品。 */
final class FusionUse {
    private static final Logger log = LoggerFactory.getLogger(FusionUse.class);

    private FusionUse() {}

    // 2048406 说明列出的 19 种产物。额外的首领碎片可以投入，不会自动扩展产物名单。
    private static final List<Integer> SOUL_REWARDS = List.of(
            2432578, 2432577, 2432579, 2432576, 2432575,
            2431660, 2431710, 2431662, 2433446, 2431753, 2433515, 2431896,
            2431661, 2433591, 2433592, 2431964, 2431711, 2433593, 2432138);

    static String apply(Character chr, short source, int id, short first, short second, int firstId, int secondId) {
        if (chr == null || !chr.isAlive()) return "当前状态不能使用融合机。";
        var info = ItemInformationProvider.getInstance();
        var result = settle(chr.getInventory(InventoryType.USE), source, id, first, second, firstId, secondId,
                info, chr.getClient(), Randomizer::nextInt);
        if (result.error() != null) return result.error();
        chr.sendPacket(PacketCreator.modifyInventory(true, result.changes()));
        String name = info.getName(result.reward());
        chr.message("融合完成，获得 " + (name == null || name.isBlank() ? result.reward() : name) + " ×1。");
        return null;
    }

    record Result(String error, int reward, List<ModifyInventory> changes) {
        static Result reject(String reason) { return new Result(reason, 0, List.of()); }
    }

    static Result settle(Inventory use, short source, int id, short first, short second, int firstId, int secondId,
                         ItemInformationProvider info, Client client, IntUnaryOperator roll) {
        if (id == 2048402) return Result.reject("宝石合成机当前无法使用。");
        if (use.getType() != InventoryType.USE || source <= 0 || first <= 0 || second <= 0
                || source > use.getSlotLimit() || first > use.getSlotLimit() || second > use.getSlotLimit()
                || source == first || source == second || first == second && firstId != secondId) {
            return Result.reject("请指定融合机和两份有效的消耗栏材料。");
        }
        Item machine = use.getItem(source);
        Item a = use.getItem(first);
        Item b = use.getItem(second);
        if (machine == null || machine.getItemId() != id || a == null || a.getItemId() != firstId
                || b == null || b.getItemId() != secondId || first != second && a == b) {
            return Result.reject("原格中的融合机或材料已变动，请重新选择。");
        }
        List<Integer> rewards = rewards(id, firstId, secondId);
        if (rewards.isEmpty()) return Result.reject("这两份材料不能用于当前融合机。");
        if (!info.itemExists(id) || !info.itemExists(firstId) || !info.itemExists(secondId)) {
            return Result.reject("融合机或材料资料不完整。");
        }
        if (id == 2048403 && (!normalScroll(info, firstId) || !normalScroll(info, secondId))) {
            return Result.reject("请使用两张普通装备卷轴，不能使用专用卷轴。");
        }
        for (int output : rewards) {
            if (!info.itemExists(output)) return Result.reject("融合产物资料不完整，未消耗材料。");
        }
        if (id == 2048401) {
            // Shop.createFromDB 与实际 NPC 商店共用 shopitems。检查必须在背包上锁前完成。
            try (var connection = DatabaseConnection.getConnection();
                 var stmt = connection.prepareStatement(JdbcStatements.sql(FusionUse.class, "settleSelectShopitems"))) {
                stmt.setInt(1, firstId);
                stmt.setInt(2, secondId);
                try (var rows = stmt.executeQuery()) {
                    if (rows.next()) return Result.reject("NPC 商店出售的配方不能用于融合。");
                }
            } catch (SQLException | RuntimeException ex) {
                log.warn("NPC recipe lookup failed for {} and {}", firstId, secondId, ex);
                return Result.reject("暂时无法核对商店配方，未消耗材料。");
            }
        }
        int rewardId = rewards.get(rewards.size() == 1 ? 0 : roll.applyAsInt(rewards.size()));
        short limit = info.getSlotMax(client, rewardId);
        if (limit < 1) return Result.reject("无法确认产物的背包容量。");
        boolean unique = info.isPickupRestricted(rewardId);
        Item reward = new Item(rewardId, (short) 0, (short) 1);
        if (id == 2048400 || id == 2048401 || id == 2048403) reward.setFlag(ItemConstants.UNTRADEABLE);

        // 全部为 USE。只持有一把背包锁，预排时计入本次扣除释放的格子。
        use.lockInventory();
        try {
            long now = System.currentTimeMillis();
            if (!present(use, source, machine, now) || !present(use, first, a, now) || !present(use, second, b, now)
                    || first == second && a.getQuantity() < 2) {
                return Result.reject("材料不足、已锁定、已过期或已移位。");
            }
            short empty = 0;
            Item merge = null;
            for (int slot = 1; slot <= use.getSlotLimit(); slot++) {
                Item old = use.getItem((short) slot);
                int left = old == null ? 0 : old.getQuantity() - (slot == source ? 1 : 0)
                        - (slot == first ? 1 : 0) - (slot == second ? 1 : 0);
                if (old == null || left == 0 && (slot == source || slot == first || slot == second)) {
                    if (empty == 0) empty = (short) slot;
                } else if (old.getItemId() == rewardId) {
                    if (unique) return Result.reject("已有该唯一道具，请先整理消耗栏。");
                    if (merge == null && left > 0 && left < limit && old.getPosition() == slot
                            && old.getFlag() == reward.getFlag() && old.getExpiration() == -1
                            && old.getPetId() == -1 && old.getSN() == 0
                            && "".equals(old.getGiftFrom()) && "".equals(old.getOwner())) merge = old;
                }
            }
            if (merge == null && empty == 0) return Result.reject("消耗栏空间不足，未消耗材料。");
            List<ModifyInventory> changes = new ArrayList<>(4);
            take(use, machine, 1, changes);
            take(use, a, first == second ? 2 : 1, changes);
            if (first != second) take(use, b, 1, changes);
            if (merge != null) {
                merge.setQuantity((short) (merge.getQuantity() + 1));
                changes.add(new ModifyInventory(1, merge));
            } else {
                reward.setPosition(empty);
                use.addItemAt(empty, reward);
                changes.add(new ModifyInventory(0, reward));
            }
            return new Result(null, rewardId, changes);
        } finally {
            use.unlockInventory();
        }
    }

    private static boolean present(Inventory use, short slot, Item item, long now) {
        return use.getItem(slot) == item && item.getPosition() == slot && item.getItemType() == 2
                && item.getPetId() == -1 && AnvilUse.usable(item, now);
    }

    private static void take(Inventory use, Item item, int count, List<ModifyInventory> changes) {
        if (item.getQuantity() == count) {
            use.removeSlot(item.getPosition());
            changes.add(new ModifyInventory(3, item));
        } else {
            item.setQuantity((short) (item.getQuantity() - count));
            changes.add(new ModifyInventory(1, item));
        }
    }

    /** 192 只列出产物种类，没有逐项权重。采用等权；两张不同部位的卷轴在两类书中等权。 */
    static List<Integer> rewards(int machine, int a, int b) {
        return switch (machine) {
            case 2048400 -> mastery(a) && mastery(b) ? List.of(2290803) : List.of();
            case 2048401 -> a / 10000 == 251 && b / 10000 == 251 ? List.of(2049144, 2049145, 2049146) : List.of();
            case 2048403 -> {
                int x = scrollBook(a);
                int y = scrollBook(b);
                if (x == 0 || y == 0) yield List.of();
                yield x == y ? List.of(x) : List.of(x, y);
            }
            case 2048406 -> shard(a) && shard(b) ? SOUL_REWARDS : List.of();
            default -> List.of();
        };
    }

    // 与 S9 ItemInformationProvider.usableMasteryBooks 的 083 普通能手册范围一致。
    private static boolean mastery(int id) {
        return id >= 2290000 && id <= 2290139;
    }

    private static boolean normalScroll(ItemInformationProvider info, int id) {
        var stats = info.getEquipStats(id);
        int chance = stats == null ? 0 : stats.getOrDefault("success", 0);
        return chance > 0 && chance <= 100 && info.getScrollReqs(id).isEmpty();
    }

    private static int scrollBook(int id) {
        int t = id / 100;
        if (t >= 20421 && t <= 20426 || t >= 20430 && t <= 20434 || t >= 20436 && t <= 20438
                || t >= 20440 && t <= 20449 || t >= 20452 && t <= 20455 || t == 20460 || t == 20461
                || t == 20478) return 2028158;
        return switch (t) {
            case 20400, 20404, 20405, 20406, 20407, 20408, 20409, 20410, 20415,
                    20462, 20465, 20466, 20479 -> 2028159;
            case 20401, 20402, 20403, 20411, 20413, 20463, 20467, 20492 -> 2028160;
            default -> 0;
        };
    }

    static boolean shard(int id) {
        if (SOUL_REWARDS.contains(id)) return true;
        return switch (id) {
            case 2431655, 2431656, 2431657, 2431658, 2431659, 2431709, 2431752, 2431895, 2431963,
                    2433844, 2433845, 2434470, 2435031, 2435369, 2436039, 2436980, 2437478,
                    2438396, 2439567, 2439568, 2634499 -> true;
            default -> false;
        };
    }
}
