package org.gms.server;

import org.gms.client.inventory.Equip;
import org.gms.constants.id.ItemId;
import org.gms.constants.inventory.ItemConstants;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;

/** 2048401 产出的专用混沌卷。只允许 192 的两组 req 装备，不扩大普通混沌卷范围。 */
public final class FusionChaosScroll {
    private FusionChaosScroll() {}

    public static boolean is(int id) {
        return id >= 2049144 && id <= 2049146;
    }

    private static boolean allowed(int id) {
        return id >= 1112763 && id <= 1112778 || id >= 1132192 && id <= 1132207;
    }

    public static boolean applicable(int id, int target, short flags, Map<String, Integer> stats) {
        if (!is(id) || !allowed(target) || (flags & ItemConstants.LOCK) != 0 || stats == null) return false;
        return stats.getOrDefault("success", 0) == (id == 2049144 ? 60 : id == 2049145 ? 40 : 30)
                && stats.getOrDefault("cursed", 0) == (id == 2049144 ? 0 : 100)
                && stats.getOrDefault("randstat", 0) == 1
                && stats.getOrDefault("noNegative", 0) == (id == 2049144 ? 0 : 1);
    }

    /** 缺失、截断、重复或错配的 req 一律不扣。普通卷的空 req 规则不适用。 */
    public static boolean target(Equip e, List<Integer> req, Map<String, Integer> template) {
        if (template == null || template.getOrDefault("cash", 0) != 0 || e.getUpgradeSlots() <= 0
                || !allowed(e.getItemId()) || req == null || req.size() != 32 || !req.contains(e.getItemId())
                || !req.stream().allMatch(v -> v != null && allowed(v)) || new HashSet<>(req).size() != 32) return false;
        return e.getStr() > 0 || e.getDex() > 0 || e.getInt() > 0 || e.getLuk() > 0
                || e.getWatk() > 0 || e.getWdef() > 0 || e.getMatk() > 0 || e.getMdef() > 0
                || e.getAcc() > 0 || e.getAvoid() > 0 || e.getSpeed() > 0 || e.getJump() > 0
                || e.getHp() > 0 || e.getMp() > 0;
    }

    /** 197 getChaosNumber 三卷均返回 5。noNegative 只允许正向，incRandVol 不额外乘倍数。 */
    private static short roll(short old, boolean up, IntUnaryOperator random) {
        if (old <= 0) return old;
        int change = random.applyAsInt(5) + 1;
        if (!up && random.applyAsInt(2) == 0) change = -change;
        return (short) Math.min(Short.MAX_VALUE, old + change);
    }

    // 仅在核准原格、模板和材料后调用。与原生 scrollEquipWithId 一致，null 仅表示诅咒销毁。
    static Equip apply(Equip e, Map<String, Integer> stats, boolean white, int vega, boolean gm,
                       boolean perfectScrolling, IntUnaryOperator random) {
        boolean protect = ItemConstants.hasScrollProtection(e.getFlag());
        boolean keep = white || ItemConstants.hasWhiteScrollProtection(e.getFlag()) || perfectScrolling;
        e.setFlag((short) (e.getFlag() & ~ItemConstants.SHIELD_PROTECTION_MASK));
        int rate = stats.get("success");
        if (vega == ItemId.VEGAS_SPELL_60 && rate == 60) rate = 90;
        if (!gm && random.applyAsInt(100) >= rate) {
            if (!keep) e.setUpgradeSlots((byte) (e.getUpgradeSlots() - 1));
            return !protect && stats.getOrDefault("cursed", 0) == 100 ? null : e;
        }
        boolean up = stats.getOrDefault("noNegative", 0) == 1;
        e.setStr(roll(e.getStr(), up, random));
        e.setDex(roll(e.getDex(), up, random));
        e.setInt(roll(e.getInt(), up, random));
        e.setLuk(roll(e.getLuk(), up, random));
        e.setWatk(roll(e.getWatk(), up, random));
        e.setWdef(roll(e.getWdef(), up, random));
        e.setMatk(roll(e.getMatk(), up, random));
        e.setMdef(roll(e.getMdef(), up, random));
        e.setAcc(roll(e.getAcc(), up, random));
        e.setAvoid(roll(e.getAvoid(), up, random));
        e.setSpeed(roll(e.getSpeed(), up, random));
        e.setJump(roll(e.getJump(), up, random));
        e.setHp(roll(e.getHp(), up, random));
        e.setMp(roll(e.getMp(), up, random));
        if (!gm) e.setUpgradeSlots((byte) (e.getUpgradeSlots() - 1));
        e.setLevel((byte) (e.getLevel() + 1));
        return e;
    }
}
