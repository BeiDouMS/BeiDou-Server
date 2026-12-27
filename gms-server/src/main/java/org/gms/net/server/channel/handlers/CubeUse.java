package org.gms.net.server.channel.handlers;

import org.gms.client.inventory.Equip;
import org.gms.server.ItemInformationProvider;
import org.gms.server.ItemOptionData;
import org.gms.server.OptionBonuses;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** 197 现金魔方。装备本体只在扣款执行或确认候选时写入。 */
final class CubeUse {
    private CubeUse() {}

    // 197 CubeConfig 默认值，千分率放大 100 倍以保留 7.1、4.76 等小数。
    static int per100k(int id, int rank) {
        if (rank < 1 || rank >= HighVersionEnhanceItems.maxCubeRank(id)) return 0;
        return switch (id) {
            case 5062000 -> rank == 1 ? 1000 : 500;
            case 5062002 -> rank == 1 ? 710 : rank == 2 ? 300 : 110;
            case 5062010 -> rank == 1 ? 1500 : rank == 2 ? 1000 : 500;
            case 5062090 -> rank == 1 ? 1100 : rank == 2 ? 1000 : 500;
            case 5062502 -> rank == 1 ? 476 : rank == 2 ? 255 : 97;
            case 5062009, 5062500, 5062501, 5062503 -> rank == 3 ? 500 : 1000;
            default -> 0;
        };
    }

    static int req(Equip equip) {
        var stats = ItemInformationProvider.getInstance().getEquipStats(equip.getItemId());
        if (stats == null || stats.getOrDefault("cash", 0) != 0) return -1;
        return stats.getOrDefault("reqLevel", -1);
    }

    record Roll(int rank, int level, int first, int second, int third) {}

    static Roll roll(Equip e, int id, Random random) {
        if (!EnhanceHandler.canReroll(e, id)) return null;
        int req = req(e);
        if (req < 0) return null;
        int action = HighVersionEnhanceItems.action(id);
        boolean main = action == 1 || action == 2;
        int current = PotentialCubeConfig.normalizeState(main ? e.getPotState() : e.getAddState());
        int rank = current + (random.nextInt(100000) < per100k(id, current) ? 1 : 0);
        var pool = StampUse.eligiblePool(e, req, main, rank, ItemOptionData.getInstance());
        var same = new ArrayList<Integer>();
        var below = new ArrayList<Integer>();
        for (int option : pool) {
            if (option / 1000 != 31 && (option % 1000 <= 14 || option % 1000 == 81)) continue;
            if (StampUse.current(option, rank, main)) same.add(option);
            else if (StampUse.lower(option, rank, main)) below.add(option);
        }
        if (same.isEmpty()) return null;
        boolean hasThird = (main ? e.getPotential3() : e.getBonusPotential3()) > 0;
        // 197 GameConstants.potentialIDFits 第 2 条为 3%，第 3 条为 1%。
        // 197 重洗至少两行，已有第三行时保留行数。空的低阶池回退到当前档合法行。
        return new Roll(rank, OptionBonuses.level(req), pick(random, same),
                pick(random, below.isEmpty() || random.nextInt(100) < 3 ? same : below),
                hasThird ? pick(random, below.isEmpty() || random.nextInt(100) < 1 ? same : below) : 0);
    }

    private static int pick(Random random, List<Integer> pool) {
        return pool.get(random.nextInt(pool.size()));
    }
}
