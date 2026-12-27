package org.gms.server;

import org.gms.server.life.MonsterDropEntry;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;
import org.gms.client.Character;

/** 083 增补表。只在正式战场最终怪死亡时追加一次抽取，既有掉落及其倍率保持原样。 */
public final class SoulBossDrops {
    private SoulBossDrops() {}
    private record Source(int map, int fragment, int bit) {}
    private static final short AREA = -28210;

    private static Source source(int boss) {
        return switch (boss) {
            case 8800002 -> new Source(280030000, 2431710, 1);
            case 8820001 -> new Source(270050100, 2431661, 2);
            case 8860000 -> new Source(272030400, 2431753, 4);
            case 8910100 -> new Source(105200111, 2433515, 8);
            case 8900100 -> new Source(105200211, 2433446, 16);
            case 8920100 -> new Source(105200311, 2433591, 32);
            case 8930100 -> new Source(105200411, 2433592, 64);
            default -> null;
        };
    }

    public static List<MonsterDropEntry> preview(int boss, List<MonsterDropEntry> original) {
        var source = source(boss);
        if (source == null) return original;
        var result = new ArrayList<>(original);
        add(result, source.fragment(), 350000);
        add(result, 2590004, 100000);
        add(result, 2435719, 200000);
        return result.size() == original.size() ? original : result;
    }

    private static void add(List<MonsterDropEntry> all, int id, int chance) {
        if (all.stream().noneMatch(e -> e.itemId == id && e.questid <= 0)) {
            all.add(new MonsterDropEntry(id, chance, 1, 1, (short)0));
        }
    }

    // 与工坊同一时区，每日 04:00 换日。只限追加的抽取，不限制既有奖励或改变原远征报名。
    static String claim(String current, int bit, Instant now) {
        long day = now.atZone(ZoneId.of("Asia/Shanghai")).minusHours(4).toLocalDate().toEpochDay();
        int mask = 0;
        if (current != null) {
            if (!current.matches("sb1:[0-9]{1,8}:[0-9]{1,3}")) return null;
            String[] parts = current.split(":");
            long recorded = Long.parseLong(parts[1]);
            if (recorded > day) return null;
            if (recorded == day) mask = Integer.parseInt(parts[2]);
        }
        if (mask > 127 || (mask & bit) != 0) return null;
        return "sb1:" + day + ":" + (mask | bit);
    }

    public static List<MonsterDropEntry> forKill(Character owner, int map, int boss, List<MonsterDropEntry> original) {
        return forKill(owner, map, boss, original, id -> true);
    }

    /** 先筛本角色有资格抽取的增补项，混合模式下同一角色的共享和个人项合并占一次日限。 */
    public static List<MonsterDropEntry> forKill(Character owner, int map, int boss,
                                                  List<MonsterDropEntry> original, IntPredicate eligible) {
        var source = source(boss);
        if (source == null || source.map() != map || owner == null || owner.getId() <= 0) return original;
        var entries = preview(boss, original);
        if (entries == original) return original;
        entries.subList(original.size(), entries.size()).removeIf(entry -> !eligible.test(entry.itemId));
        if (entries.size() == original.size()) return original;
        synchronized (owner) {
            var data = owner.getAreaInfos();
            String update = claim(data.get(AREA), source.bit(), Instant.now());
            if (update == null) return original;
            data.put(AREA, update);
            return entries;
        }
    }
}
