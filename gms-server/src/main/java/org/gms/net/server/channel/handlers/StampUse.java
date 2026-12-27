package org.gms.net.server.channel.handlers;

import org.gms.client.inventory.Equip;
import org.gms.server.ItemOptionData;
import org.gms.server.OptionBonuses;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** 197 InventoryHandler.UseAdditional[Add]Item 的补行规则。扣印章、发包由持有背包锁的调用方执行。 */
public final class StampUse {
    private StampUse() {
    }

    /** 只接受真实的当前档位数据。没有数据时返回空池，不退回其他部位或编造编号。 */
    public static List<Integer> eligiblePool(Equip equip, int reqLevel, boolean main) {
        return eligiblePool(equip, reqLevel, main, ItemOptionData.getInstance());
    }

    static List<Integer> eligiblePool(Equip equip, int reqLevel, boolean main, ItemOptionData data) {
        if (equip == null) return List.of();
        return eligiblePool(equip, reqLevel, main, rank(equip, main), data);
    }

    /** 魔方可在不修改装备的前提下按即将写入的品级（1..4）试算。 */
    public static List<Integer> eligiblePool(Equip equip, int reqLevel, boolean main, int rank, ItemOptionData data) {
        if (equip == null || reqLevel < 0 || data == null || rank < 1 || rank > 4) return List.of();
        int level = optionLevel(reqLevel);
        List<Integer> result = new ArrayList<>();
        for (int id : data.getAllIds()) {
            if (!current(id, rank, main) && !lower(id, rank, main)) continue;
            int required = data.getReqLevel(id);
            if (required < 0 || required > reqLevel) continue;
            List<ItemOptionData.OptionLevel> levels = data.getOption(id);
            if (levels == null || levels.size() < level) continue;
            ItemOptionData.OptionLevel row = levels.get(level - 1);
            if (row == null || row.getLevel() != level || !OptionBonuses.active(row)) continue;
            int type = data.getOptionType(id);
            // 197 MapleItemInformationProvider 对未标注的 optionType 默认取 0。
            // S9 也以 -1 表示缺少整个 info，须由有效文案与真实等级行共同确认。
            if (type == -1) {
                String text = data.getString(id);
                if (text == null || text.isBlank()) continue;
                type = 0;
            }
            if (fits(type, equip.getItemId())) result.add(id);
        }
        return result;
    }

    /**
     * 0 拒绝，1 成功，2 合法失败。仅后两种结果消耗一枚印章。
     * pool 须由服务端针对同一件装备和同一组潜能生成，不能采用客户端给出的词条。
     */
    public static byte apply(Equip equip, int stampId, int percent, int reqLevel, List<Integer> pool, Random rng) {
        int action = HighVersionEnhanceItems.action(stampId);
        if ((action != 12 && action != 13) || percent != HighVersionEnhanceItems.stampSuccessPercent(stampId)
                || percent <= 0 || percent > 100 || equip == null || reqLevel < 0 || rng == null
                || pool == null || pool.isEmpty() || equip.getQuantity() != 1) return 0;
        boolean main = action == 12;
        int rank = rank(equip, main);
        int first = main ? equip.getPotential1() : equip.getBonusPotential1();
        int second = main ? equip.getPotential2() : equip.getBonusPotential2();
        int third = main ? equip.getPotential3() : equip.getBonusPotential3();
        // 必须已有连续且品级正确的 1 或 2 行。拒绝未开潜能、断行、溢出和已满的目标。
        if (rank == 0 || third != 0 || !current(first, rank, main) || !pool.contains(first)) return 0;
        if (second != 0 && ((!current(second, rank, main) && !lower(second, rank, main))
                || !pool.contains(second))) return 0;
        int level = optionLevel(reqLevel);
        int oldLevel = main ? equip.getPotOptionLevel() : equip.getAddOptionLevel();
        if (oldLevel != 0 && oldLevel != level) return 0; // 补行不能改变已有词条的取值档

        List<Integer> same = new ArrayList<>();
        List<Integer> below = new ArrayList<>();
        for (Integer id : pool) {
            if (id == null) continue;
            if (current(id, rank, main)) same.add(id);
            if (lower(id, rank, main)) below.add(id);
        }
        if (same.isEmpty() && below.isEmpty()) return 0;
        if (rng.nextInt(100) >= percent) return 2;
        // GameConstants.potentialIDFits 的第 2/5 行同阶 3%，第 3/6 行同阶 1%。
        boolean addSecond = second == 0;
        boolean useSame = below.isEmpty() || (!same.isEmpty() && rng.nextInt(100) < (addSecond ? 3 : 1));
        List<Integer> candidates = useSame ? same : below;
        int option = candidates.get(rng.nextInt(candidates.size()));
        if (main) {
            if (addSecond) equip.setPotential2(option);
            else equip.setPotential3(option);
            equip.setPotOptionLevel(level);
        } else {
            if (addSecond) equip.setBonusPotential2(option);
            else equip.setBonusPotential3(option);
            equip.setAddOptionLevel(level);
        }
        return 1;
    }

    private static int rank(Equip equip, boolean main) {
        int value = main ? equip.getPotState() : equip.getAddState();
        if (value >= 17 && value <= 20) value -= 16;
        return value >= 1 && value <= 4 ? value : 0;
    }

    private static int optionLevel(int reqLevel) {
        return Math.max(1, Math.min(20, (reqLevel - 1) / 10 + 1));
    }

    // 197 GameConstants.potentialIDFits / isBlockedPotential。潜能编号在背包协议中是无符号 16 位。
    static boolean current(int id, int rank, boolean main) {
        if (id < 10001 || id > 0xffff || rank < 1 || rank > 4) return false;
        int start = rank * 10000 + (main ? 0 : 2000);
        if (main && rank >= 3) {
            return id >= start + 41 && id < start + 2000 && id / 100 != 307 && id / 100 != 407;
        }
        return id >= start + 41 && id < start + 1000;
    }

    static boolean lower(int id, int rank, boolean main) {
        if (rank < 1 || rank > 4) return false;
        if (rank > 1) return current(id, rank - 1, main);
        return main ? id >= 10001 && id <= 10041 : id >= 12001 && id <= 12020;
    }

    // 197 GameConstants.optionTypeFits。徽章 118 和纹章 119 的适用部位不同。
    static boolean fits(int type, int itemId) {
        int part = itemId / 10000;
        int family = itemId / 1000;
        boolean weapon = family >= 1212 && family <= 1214 || part >= 122 && part <= 133
                || part == 134 && itemId != 1342069 || part >= 136 && part <= 138
                || family == 1402 || family == 1403 || part >= 141 && part <= 149
                || part >= 152 && part <= 159;
        boolean offhand = family == 1098 || family == 1099 || part == 135;
        boolean offense = weapon || offhand || part == 119;
        if (part < 100 || part > 119 && !offense && family != 1672 && part != 180) return false;
        return switch (type) {
            case 0 -> true;
            case 10 -> offense || part == 109;
            case 11 -> !offense;
            case 20 -> part == 100 || part >= 104 && part <= 108 || part == 110
                    || part == 113 || part == 118 || family == 1672;
            case 21 -> part == 180;
            case 40 -> part == 111 || part == 112 || part >= 101 && part <= 103;
            case 51 -> part == 100;
            case 52 -> part == 104 || part == 105;
            case 53 -> part == 104;
            case 54 -> part == 108;
            case 55 -> part == 107;
            default -> false;
        };
    }
}
