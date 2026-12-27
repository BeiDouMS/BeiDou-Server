/*
 * 轮回星火。依据本机 197 的 NirvanaFlame、ItemConstants 和 config/nflame.properties。
 * 083 继续使用已有的 19 个 short 属性和 spark 标记，不向装备基础属性累计旧结果。
 */
package org.gms.net.server.channel.handlers;

import org.gms.client.inventory.Equip;
import org.gms.client.inventory.FlameTrade;
import org.gms.client.inventory.NirvanaFlame;
import org.gms.constants.inventory.ItemConstants;
import org.gms.server.ItemInformationProvider;
import org.gms.util.Randomizer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntUnaryOperator;

public final class FlameRollHandler {
    public static final int FLAME_POWERFUL = 2048716;
    public static final int FLAME_ETERNAL = 2048717;
    public static final int FLAME_BLACK = 2048753;
    public static final int LEGACY_FLAME_POWERFUL = 5064501;
    public static final int LEGACY_FLAME_ETERNAL = 5064502;
    public static final Set<Integer> ALLOWED_FLAME_IDS = Set.of(FLAME_POWERFUL, FLAME_ETERNAL,
            2048748, 2048751, FLAME_BLACK, 2048755, LEGACY_FLAME_POWERFUL, LEGACY_FLAME_ETERNAL);

    private static final List<String> FIELDS = List.of(
            "nstr", "ndex", "nint", "nluk", "nhp", "nmp", "nwatk", "nmatk",
            "nwdef", "nmdef", "nacc", "navoid", "nhands", "nspeed", "njump",
            "nbossDamage", "nignorePDR", "ntotalDamage", "nallStat");

    private FlameRollHandler() {}

    /** 记录值而非持有可变的 Equip 或 NirvanaFlame，候选可跨包比较。 */
    public record Candidate(List<Short> values, short spark) {
        public Candidate {
            if (values.size() != FIELDS.size()) throw new IllegalArgumentException("flame field count");
            values = List.copyOf(values);
        }

        public Candidate(NirvanaFlame f, short spark) {
            this(List.of(f.getNstr(), f.getNdex(), f.getNint(), f.getNluk(), f.getNhp(), f.getNmp(),
                    f.getNwatk(), f.getNmatk(), f.getNwdef(), f.getNmdef(), f.getNacc(), f.getNavoid(),
                    f.getNhands(), f.getNspeed(), f.getNjump(), f.getNbossDamage(), f.getNignorePDR(),
                    f.getNtotalDamage(), f.getNallStat()), spark);
        }

        public NirvanaFlame flame() {
            var result = new HashMap<String, Integer>();
            for (int i = 0; i < FIELDS.size(); i++) result.put(FIELDS.get(i), values.get(i).intValue());
            return NirvanaFlame.fromRoll(result);
        }
    }

    public static Candidate current(Equip equip) {
        return new Candidate(equip.getNirvanaFlame(), equip.getSpark());
    }

    static boolean templateRestricted(int id) {
        ItemInformationProvider ii = ItemInformationProvider.getInstance();
        return ii.isUntradeableRestricted(id) || ii.isAccountRestricted(id) || ii.isUntradeableOnEquip(id);
    }

    static void applyCandidate(Equip equip, Candidate chosen, boolean restricted) {
        equip.setNirvanaFlame(chosen.flame());
        equip.setSpark(chosen.spark());
        FlameTrade.onFlame(equip, restricted);
    }

    public static void applyCandidate(Equip equip, Candidate chosen) {
        applyCandidate(equip, chosen, templateRestricted(equip.getItemId()));
    }

    public static boolean isChoiceFlame(int id) {
        return switch (id) {
            case 2048748, 2048751, FLAME_BLACK, 2048755, LEGACY_FLAME_POWERFUL -> true;
            default -> false;
        };
    }

    /** 197 配置中的最低档位。0 表示未接入的道具。 */
    public static int flameTier(int id) {
        return switch (id) {
            case FLAME_POWERFUL, 2048748, 2048751, LEGACY_FLAME_POWERFUL -> 1;
            case FLAME_ETERNAL, FLAME_BLACK, 2048755, LEGACY_FLAME_ETERNAL -> 2;
            default -> 0;
        };
    }

    public static boolean isBossEquip(Equip equip) {
        if (equip == null) return false;
        var stats = ItemInformationProvider.getInstance().getEquipStats(equip.getItemId());
        return stats != null && stats.getOrDefault("bossReward", 0) > 0;
    }

    /** 普通火花直接重洗。需要比较新旧的类型只准进入候选流程。 */
    public static NirvanaFlame roll(Equip equip, int itemId) {
        if (isChoiceFlame(itemId)) return null;
        Candidate candidate = rollCandidate(equip, itemId);
        if (candidate == null) return null;
        applyCandidate(equip, candidate);
        return equip.getNirvanaFlame();
    }

    public static Candidate rollCandidate(Equip equip, int itemId) {
        if (equip == null || !ALLOWED_FLAME_IDS.contains(itemId)
                || (equip.getExpiration() != -1 && equip.getExpiration() <= System.currentTimeMillis())) return null;
        ItemInformationProvider info = ItemInformationProvider.getInstance();
        var material = itemId / 100 == 20487 ? info.getEquipStats(itemId) : null;
        // 这六款消费栏材料的 192 模板上限均为 250。197 的两种现金火花不检查此上限。
        int limit = material == null ? 250 : material.getOrDefault("reqEquipLevelMax", 250);
        return generate(itemId, equip.getItemId(), info.getEquipStats(equip.getItemId()), limit, Randomizer::nextInt);
    }

    // 197 从高档向低档累加权重，尚余的概率落在本道具最低档，不做归一化。
    private static final int[] RATES = {0, 100, 30, 30, 20, 10, 5, 3};

    static int selectTier(int id, int draw) {
        int min = flameTier(id);
        if (min == 0) return 0;
        int max = id == LEGACY_FLAME_ETERNAL ? 7 : min + 3;
        for (int tier = max; tier > min; tier--) {
            draw -= RATES[tier];
            if (draw < 0) return tier;
        }
        return min;
    }

    static int lineCount(int level, boolean boss, int draw) {
        if (boss) return 4;
        // 197 配置 2/3/4 条共用一个随机数，三个阈值均为 25，先尝试 4 条再应用等级上限。
        if (draw >= 25) return 1;
        return level < 30 ? 2 : level < 110 ? 3 : 4;
    }

    private record Line(int weight, String first, String second) {
        Line(int weight, String field) { this(weight, field, null); }
    }

    private static final List<Line> BASIC = List.of(
            new Line(70, "nstr"), new Line(70, "ndex"), new Line(70, "nint"), new Line(70, "nluk"),
            new Line(70, "nstr", "ndex"), new Line(70, "nstr", "nint"), new Line(70, "nstr", "nluk"),
            new Line(70, "ndex", "nint"), new Line(70, "ndex", "nluk"), new Line(70, "nint", "nluk"),
            new Line(100, "nhp"), new Line(100, "nmp"), new Line(70, "nwdef"));

    static Candidate generate(int id, int target, Map<String, Integer> stats, int limit, IntUnaryOperator next) {
        if (!ALLOWED_FLAME_IDS.contains(id) || stats == null || target / 1_000_000 != 1
                || stats.getOrDefault("cash", 0) != 0) return null;
        int level = stats.getOrDefault("reqLevel", 0);
        if (level < 0 || (id / 100 == 20487 && level > limit)) return null;
        boolean boss = stats.getOrDefault("bossReward", 0) > 0;
        boolean weapon = ItemConstants.isWeapon(target);
        // getEquipStats 将 incPAD、incMAD 映射为 PAD、MAD，不能读取已砸卷或已强化的装备实例。
        int pad = stats.getOrDefault("PAD", stats.getOrDefault("watk", 0));
        int mad = stats.getOrDefault("MAD", stats.getOrDefault("matk", 0));
        var pool = new ArrayList<>(BASIC);
        if (!weapon || pad > 0) pool.add(new Line(50, "nwatk"));
        if (!weapon || mad > 0 || pad > 0) pool.add(new Line(50, "nmatk"));
        if (level >= 130) {
            pool.add(new Line(50, "nallStat"));
            if (weapon) {
                pool.add(new Line(30, "nbossDamage"));
                pool.add(new Line(30, "ntotalDamage"));
            } else {
                pool.add(new Line(100, "nspeed"));
                pool.add(new Line(100, "njump"));
            }
        }

        int count = lineCount(level, boss, next.applyAsInt(100));
        Map<String, Integer> rolled = new HashMap<>();
        for (int i = 0; i < count; i++) {
            int tier = selectTier(id, next.applyAsInt(100));
            // 直接按权重无放回抽取，避免原实现不断重试无效词条。
            int draw = next.applyAsInt(pool.stream().mapToInt(Line::weight).sum());
            int index = 0;
            while ((draw -= pool.get(index).weight()) >= 0) index++;
            Line line = pool.remove(index);
            if (line.second() != null) {
                int paired = (level / 40 + 1) * tier;
                rolled.merge(line.first(), paired, Integer::sum);
                rolled.merge(line.second(), paired, Integer::sum);
            } else {
                int value = computeValue(line.first(), level, tier, weapon, pad, mad, boss);
                rolled.merge(line.first(), value, Integer::sum);
            }
        }
        // 保留 S9 兼容标记。实际属性始终来自 19 个独立字段。
        int best = 0;
        short spark = 0;
        for (int i = 0; i < FIELDS.size(); i++) {
            int value = rolled.getOrDefault(FIELDS.get(i), 0);
            if (value > best) {
                best = value;
                spark = (short) (i + 1);
            }
        }
        return best > 0 ? new Candidate(NirvanaFlame.fromRoll(rolled), spark) : null;
    }

    public static int computeValue(String flag, int level, int tier, boolean weapon, int pad, int mad) {
        return computeValue(flag, level, tier, weapon, pad, mad, false);
    }

    // 197 武器倍率，十万分比。用正整数向上取整，避免浮点临界值多加一点攻击。
    private static final int[] NORMAL_WEAPON = {0, 1000, 2200, 3650, 5320, 7300, 8786, 10250, 11715, 13175};
    private static final int[] BOSS_WEAPON = {0, 1000, 2000, 3000, 4400, 6050, 8000, 10250, 11715, 13175};

    static int computeValue(String flag, int level, int tier, boolean weapon, int pad, int mad, boolean boss) {
        if (level < 0 || tier < 1 || tier > 9) return 0;
        return switch (flag) {
            case "nstr", "ndex", "nint", "nluk", "nwdef" -> (level / 20 + (level > 200 ? 0 : 1)) * tier;
            case "nhp", "nmp" -> (level < 10 ? 3 : level <= 30 ? 30 : level > 200 ? 700 : level / 10 * 30) * tier;
            case "nwatk", "nmatk" -> {
                if (!weapon) yield tier;
                int base = flag.equals("nmatk") && mad > 0 ? mad : pad;
                int multiplier = (boss ? BOSS_WEAPON : NORMAL_WEAPON)[tier];
                yield (int) Math.ceilDiv((long) (level / 40 + 1) * multiplier * Math.max(0, base), 100_000L);
            }
            case "nbossDamage" -> 2 * tier;
            case "nspeed", "njump", "nallStat", "ntotalDamage" -> tier;
            default -> 0;
        };
    }
}
