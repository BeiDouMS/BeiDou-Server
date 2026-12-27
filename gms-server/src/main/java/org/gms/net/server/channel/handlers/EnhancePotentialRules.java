/*
 * EnhancePotentialRules — 高版本潜能词条与升阶纯算法（BWiki 口径，便于单测覆盖）。
 *
 * 严格隔离主/附加潜能：主潜能只写 potential1..3 / potState / potOptionLevel；
 * 附加潜能只写 bonusPotential1..3 / addState / addOptionLevel。
 * 统一品级口径 1=B(Rare), 2=A(Epic), 3=S(Unique), 4=SS(Legendary)。
 */
package org.gms.net.server.channel.handlers;

import org.gms.client.inventory.Equip;
import org.gms.server.ItemInformationProvider;
import org.gms.server.ItemOptionData;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 潜能 roll / 升阶规则（无 IO、可单测）。
 */
public final class EnhancePotentialRules {

    private EnhancePotentialRules() {
    }

    /** 第 2/3 条出当前品级的基础概率（黑魔方 20%，其余 15%）。 */
    public static int sameLineRatePerMil(boolean blackCube) {
        return blackCube ? 200 : 150;
    }

    /** 按装备 reqLevel 计算潜能词条等级档位并钳制到 [1, 20]。 */
    public static int optionLevel(int reqLevel) {
        return Math.max(1, Math.min(20, (reqLevel - 1) / 10 + 1));
    }

    /** 按部位（武器/副手/徽章 vs 防具/饰品）从 ItemOptionData 过滤合法 optionId。 */
    public static List<Integer> legalityOptions(Equip equip, int reqLevel, boolean weaponPart) {
        ItemOptionData data = ItemOptionData.getInstance();
        List<Integer> all = data.getAllIds();
        List<Integer> out = new ArrayList<>();
        for (int id : all) {
            // Equip.potential1..3 / bonusPotential1..3 与客户端 ItemParser 均为有符号 short(int16_t)，
            // 超过 Short.MAX_VALUE(32767) 的 6 位 id 会溢出为负数导致 Tooltip 与战斗统计双双失效。
            if (id <= 0 || id > Short.MAX_VALUE) {
                continue;
            }
            int optType = data.getOptionType(id);
            int optReq = data.getReqLevel(id);
            if (optReq > reqLevel) {
                continue;
            }
            boolean weaponOption = optType == 10;
            if (optType < 0) {
                continue; // 无 optionType 的条目不参与（如纯状态异常/无部位条目）
            }
            if (weaponPart == weaponOption) {
                out.add(id);
            }
        }
        if (out.isEmpty()) {
            // 安全兜底：某槽无合法 option 时退化为全部在 short 范围内的已加载 option id，再退化为 1..50。
            for (int id : all) {
                if (id > 0 && id <= Short.MAX_VALUE) {
                    out.add(id);
                }
            }
            return out.isEmpty() ? fallbackIds() : out;
        }
        return out;
    }

    /** 武器/副手/徽章部位判定（武器 13x/14x/15x/16x/17x，副手 109，徽章 118）。 */
    public static boolean isWeaponPart(int itemId) {
        int prefix = itemId / 10000;
        return prefix >= 130 && prefix <= 170 || prefix == 109 || prefix == 118;
    }

    private static List<Integer> fallbackIds() {
        List<Integer> ids = new ArrayList<>(50);
        for (int i = 1; i <= 50; i++) {
            ids.add(i);
        }
        return ids;
    }

    /** 按当前品级查升阶率，仅升 1 级且受魔方上限约束（F_NO_UP 不升阶）。 */
    public static int rollNextState(int currentState, int maxState, boolean noUp,
                                    int[] upRates, Random r) {
        int state = PotentialCubeConfig.normalizeState(currentState);
        if (noUp || state >= maxState || state < 1 || state > 3) {
            return Math.min(state, maxState);
        }
        int rate = upRates[Math.min(upRates.length - 1, state - 1)];
        return r.nextInt(1000) < rate ? Math.min(maxState, state + 1) : state;
    }

    /**
     * 主潜能重洗：写 3 条主潜能 + potState + potOptionLevel，不动任何附加字段。
     *
     * @return 本次实际升阶到的品级（1..4）
     */
    public static int rollMain(Equip equip, int cashId, String tier, boolean noUp, Random r) {
        int reqLevel = ItemInformationProvider.getInstance().getReqLevel(equip.getItemId());
        int state = rollNextState(equip.getPotState(), PotentialRollConfig.maxState(
                PotentialRollConfig.defaultPotentialFlag(cashId)), noUp,
                PotentialCubeConfig.upRates(tier), r);
        List<Integer> pool = legalityOptions(equip, reqLevel, isWeaponPart(equip.getItemId()));
        boolean black = PotentialCubeConfig.BLACK.equals(tier);
        int sameRate = sameLineRatePerMil(black);
        equip.setPotential1(pick(r, pool, state, reqLevel, isWeaponPart(equip.getItemId())));
        equip.setPotential2(r.nextInt(1000) < sameRate
                ? pick(r, pool, state, reqLevel, isWeaponPart(equip.getItemId()))
                : pick(r, pool, Math.max(1, state - 1), reqLevel, isWeaponPart(equip.getItemId())));
        equip.setPotential3(r.nextInt(1000) < sameRate
                ? pick(r, pool, state, reqLevel, isWeaponPart(equip.getItemId()))
                : pick(r, pool, Math.max(1, state - 1), reqLevel, isWeaponPart(equip.getItemId())));
        equip.setPotState(state);
        equip.setPotOptionLevel(optionLevel(reqLevel));
        return state;
    }

    /**
     * 附加潜能重洗：写 3 条 bonusPotential + addState + addOptionLevel，不动任何主潜能字段。
     */
    public static int rollAdditional(Equip equip, int cashId, String tier, boolean noUp, Random r) {
        int reqLevel = ItemInformationProvider.getInstance().getReqLevel(equip.getItemId());
        int state = rollNextState(equip.getAddState(), PotentialRollConfig.maxState(
                PotentialRollConfig.defaultPotentialFlag(cashId)), noUp,
                PotentialCubeConfig.upRates(tier), r);
        List<Integer> pool = legalityOptions(equip, reqLevel, isWeaponPart(equip.getItemId()));
        boolean black = PotentialCubeConfig.BLACK.equals(tier);
        int sameRate = sameLineRatePerMil(black);
        boolean weaponPart = isWeaponPart(equip.getItemId());
        equip.setBonusPotential1(pick(r, pool, state, reqLevel, weaponPart));
        equip.setBonusPotential2(r.nextInt(1000) < sameRate
                ? pick(r, pool, state, reqLevel, weaponPart)
                : pick(r, pool, Math.max(1, state - 1), reqLevel, weaponPart));
        equip.setBonusPotential3(r.nextInt(1000) < sameRate
                ? pick(r, pool, state, reqLevel, weaponPart)
                : pick(r, pool, Math.max(1, state - 1), reqLevel, weaponPart));
        equip.setAddState(state);
        equip.setAddOptionLevel(optionLevel(reqLevel));
        return state;
    }

    /**
     * 按品级从合法池中挑一条 optionId；优先选 optionType 与部位匹配且 reqLevel 适配的条目，
     * 并尽量选该品级对应的高等级段（用 optionType/reqLevel 过滤后的池中随机）。
     */
    private static int pick(Random r, List<Integer> pool, int state, int reqLevel, boolean weaponPart) {
        if (pool.isEmpty()) {
            return 1;
        }
        // 品级越高偏向越靠后的高价值 option id（197 ItemOption.img 按品级分块排布）。
        int from = Math.min(pool.size() - 1, (state - 1) * pool.size() / 4);
        int to = Math.max(from + 1, state * pool.size() / 4);
        return pool.get(from + r.nextInt(Math.min(pool.size(), to) - from));
    }
}
