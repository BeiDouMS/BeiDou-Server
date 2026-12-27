package org.gms.server;

import org.gms.client.inventory.Equip;
import org.gms.server.ItemOptionData.OptionLevel;
import org.gms.server.ItemOptionData.OptionType;

/** 装备潜能基础值。伤害、暴击、掉宝等独立修正仍由 PotentialStatProvider 负责。 */
public final class OptionBonuses {
    private static final OptionType[] BASE = {
            OptionType.incSTR, OptionType.incDEX, OptionType.incINT, OptionType.incLUK,
            OptionType.incMHP, OptionType.incMMP, OptionType.incPAD, OptionType.incMAD
    };
    private static final OptionType[] RATE = {
            OptionType.incSTRr, OptionType.incDEXr, OptionType.incINTr, OptionType.incLUKr,
            OptionType.incMHPr, OptionType.incMMPr
    };
    private static final OptionType[] COMBAT = {
            OptionType.incPADr, OptionType.incMADr, OptionType.incCr, OptionType.incCriticaldamage,
            OptionType.ignoreTargetDEF, OptionType.incAsrR, OptionType.incRewardProp,
            OptionType.incMesoProp, OptionType.incDAMr
    };

    // 顺序与客户端 Data/OptionLines.h 的 Stats 相同。
    public final int[] flat = new int[8];
    public final int[] rate = new int[6];

    public static boolean active(OptionLevel row) {
        if (row == null) return false;
        return hasValue(row, BASE) || hasValue(row, RATE) || hasValue(row, COMBAT);
    }

    private static boolean hasValue(OptionLevel row, OptionType[] types) {
        for (var type : types) {
            Integer value = row.get(type);
            if (value != null && value != 0) return true;
        }
        return false;
    }

    public static int level(int req) {
        return Math.max(1, Math.min(20, (req - 1) / 10 + 1));
    }

    public void add(Equip equip) {
        if (equip.getPotential1() == 0 && equip.getPotential2() == 0 && equip.getPotential3() == 0
                && equip.getBonusPotential1() == 0 && equip.getBonusPotential2() == 0
                && equip.getBonusPotential3() == 0) return;
        // 背包协议未另传档位。基础值与客户端均按当前装备需求等级重算。
        int main = level(ItemInformationProvider.getInstance().getReqLevel(equip.getItemId()));
        int bonus = main;
        add(equip.getPotential1(), main);
        add(equip.getPotential2(), main);
        add(equip.getPotential3(), main);
        add(equip.getBonusPotential1(), bonus);
        add(equip.getBonusPotential2(), bonus);
        add(equip.getBonusPotential3(), bonus);
    }

    public void add(int id, int level) {
        if (id < 10000 || level < 1) return;
        var levels = ItemOptionData.getInstance().getOption(id);
        if (levels == null || levels.size() < level) return;
        var row = levels.get(level - 1);
        if (row == null || row.getLevel() != level) return;
        accumulate(row, BASE, flat);
        accumulate(row, RATE, rate);
    }

    private static void accumulate(OptionLevel row, OptionType[] types, int[] total) {
        for (int i = 0; i < types.length; i++) {
            Integer value = row.get(types[i]);
            if (value != null) total[i] += value;
        }
    }

    public int extra(int index, int value, int allStat) {
        int base = value + flat[index];
        int pct = rate[index] + (index < 4 ? allStat : 0);
        return flat[index] + (int) Math.floorDiv((long) base * pct, 100);
    }
}
