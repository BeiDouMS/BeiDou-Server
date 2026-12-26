package org.gms.service;

import org.gms.client.Character;
import org.gms.client.Skill;
import org.gms.client.inventory.VCoreSkillEntry;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** TMS282.5 data/protocol/tms282.3/vmatrix-data.json，coreGroup.skill 与 CoreData.connectSkill[0]。
 * 本端只登记已实际授予的主技能，未加载的技能与特殊核心不得消费 V 点。 */
public final class VCoreCatalog {
    public static final int ACTIVE = 3;
    public static final int POINT_CAP = 9999;
    private static final Map<Integer, Map<Integer, Integer>> GROUPS = new HashMap<>();

    private VCoreCatalog() {}

    private static void add(int job, int... pairs) {
        Map<Integer, Integer> group = new LinkedHashMap<>();
        for (int n = 0; n < pairs.length; n += 2) group.put(pairs[n], pairs[n + 1]);
        GROUPS.put(job, group);
    }

    static {
        add(112, 10010001, 400011001, 10010013, 400011027, 10010026, 400011073, 10010041, 400011124);
        add(122, 10010002, 400011003, 10010014, 400011052, 10010027, 400011072, 10010042, 400011131);
        add(132, 10010003, 400011004, 10010015, 400011054, 10010028, 400011068, 10010043, 400011047);
        add(212, 10020001, 400021001, 10020011, 400021028, 10020024, 400021066, 10020035, 400021101);
        add(222, 10020002, 400021002, 10020012, 400021030, 10020025, 400021067, 10020036, 400021094);
        add(232, 10020003, 400021003, 10020013, 400021032, 10020026, 400021070, 10020037, 400021086);
        add(312, 10030001, 400031002, 10030006, 400031020, 10030012, 400031028, 10030020, 400031053);
        add(322, 10030004, 400031006, 10030007, 400031015, 10030013, 400031025, 10030021, 400031055);
        add(332, 10030017, 400031034, 10030018, 400031036, 10030019, 400031037, 10030022, 400031057);
        add(412, 10040001, 400041001, 10040007, 400041020, 10040016, 400041038, 10040026, 400041061);
        add(422, 10040002, 400041002, 10040008, 400041025, 10040017, 400041039, 10040027, 400041069);
        add(434, 10040003, 400041006, 10040009, 400041021, 10040018, 400041042, 10040028, 400041075);
        add(512, 10050001, 400051002, 10050009, 400051015, 10050020, 400051042, 10050029, 400051070);
        add(522, 10050002, 400051006, 10050010, 400051021, 10050021, 400051040, 10050030, 400051073);
        add(532, 10050004, 400051008, 10050011, 400051024, 10050022, 400051038, 10050031, 400051074);
        add(1112, 10010004, 400011142, 10010017, 400011055, 10010030, 400011088, 10010045, 400011048);
        add(1212, 10020008, 400021004, 10020014, 400021042, 10020027, 400021072, 10020038, 400021092);
        add(1312, 10030002, 400031003, 10030008, 400031022, 10030014, 400031030, 10030023, 400031058);
        add(1412, 10040005, 400041008, 10040010, 400041028, 10040019, 400041037, 10040029, 400041059);
        add(1512, 10050003, 400051007, 10050012, 400051016, 10050023, 400051044, 10050032, 400051058);
        add(2112, 10010010, 400011144, 10010018, 400011031, 10010031, 400010070, 10010046, 400011121);
        add(2217, 10020007, 400021012, 10020015, 400021046, 10020028, 400021073, 10020039, 400021095);
        add(2312, 10030005, 400031007, 10030009, 400031017, 10030015, 400031024, 10030024, 400031044);
        add(2412, 10040006, 400041009, 10040011, 400041022, 10040020, 400041040, 10040030, 400041055);
        add(2512, 10050006, 400051010, 10050013, 400051022, 10050024, 400051043, 10050033, 400051078);
        add(2712, 10020004, 400021005, 10020016, 400021041, 10020029, 400021071, 10020040, 400021105);
        add(3112, 10010005, 400011006, 10010019, 400011057, 10010032, 400011077, 10010047, 400011110);
        add(3122, 10010006, 400011010, 10010020, 400011038, 10010033, 400011090, 10010048, 400011112);
        add(3212, 10020005, 400021006, 10020017, 400021047, 10020030, 400021069, 10020041, 400021087);
        add(3312, 10030003, 400031071, 10030010, 400031072, 10030016, 400031074, 10030025, 400031076);
        add(3512, 10050005, 400051009, 10050014, 400051017, 10050025, 400051041, 10050034, 400051068);
        add(3612, 10040004, 400041007, 10040012, 400041029, 10040021, 400041044, 10040031, 400041057);
        add(3712, 10010011, 400011017, 10010021, 400011028, 10010034, 400011091, 10010049, 400011116);
        add(4112, 10010012, 400011026, 10010024, 400011029, 10010037, 400011104, 10010053, 400011138);
        add(4212, 10020009, 400021017, 10020019, 400021054, 10020033, 400021078, 10020044, 400021155);
        add(5112, 10010007, 400011011, 10010016, 400011032, 10010029, 400011083, 10010044, 400011127);
        add(6112, 10010008, 400011012, 10010022, 400011058, 10010035, 400011079, 10010050, 400011118);
        add(6312, 10030026, 400031061, 10030027, 400031065, 10030028, 400031062, 10030029, 400031066);
        add(6412, 10040014, 400041033, 10040015, 400041035, 10040022, 400041041, 10040032, 400041074);
        add(6512, 10050007, 400051011, 10050015, 400051018, 10050026, 400051046, 10050035, 400051072);
        add(10112, 10010009, 400011015, 10010023, 400011039, 10010036, 400011098, 10010051, 400011134);
        add(14212, 10020058, 400021158, 10020059, 400021159, 10020060, 400021161, 10020061, 400021163);
        add(15112, 10010038, 400011105, 10010039, 400011108, 10010040, 400011109, 10010052, 400011136);
        add(15212, 10020022, 400021061, 10020023, 400021063, 10020032, 400021068, 10020043, 400021099);
        add(15412, 10040034, 400041082, 10040035, 400041084, 10040036, 400041087, 10040037, 400041089);
        add(15512, 10050018, 400051334, 10050019, 400051036, 10050027, 400051047, 10050036, 400051080);
        add(16112, 10010054, 400011147, 10010055, 400011150, 10010056, 400011153, 10010057, 400011157);
        add(16212, 10020046, 400021122, 10020047, 400021123, 10020048, 400021129, 10020049, 400021130);
        add(16412, 10040023, 400041048, 10040024, 400041050, 10040025, 400041052, 10040033, 400041063);
        add(17212, 10020050, 400021134, 10020051, 400021137, 10020052, 400021138, 10020053, 400021139);
        add(17512, 10050038, 400051084, 10050039, 400051086, 10050040, 400051088, 10050041, 400051089);
    }

    public record Core(int template, int skill, int base, int limit) {}

    // TMS 282 以 2217 为龙神最终职业。本服保留第十转 2218，九转仍走转职引导。
    static int groupForCharacter(int nativeJob) {
        return nativeJob == 2218 ? 2217 : nativeJob == 2217 ? -1 : nativeJob;
    }

    public static int[] grantSkills(int nativeJob) {
        return GROUPS.getOrDefault(groupForCharacter(nativeJob), Map.of())
                .values().stream().mapToInt(Integer::intValue).toArray();
    }

    public static int[] linked(int template) {
        return switch (template) {
            case 10010001 -> new int[]{400011002};
            case 10010006 -> new int[]{400011163};
            case 10010010 -> new int[]{400011146};
            case 10020015 -> new int[]{400020046, 400020051};
            case 10020022 -> new int[]{400021062};
            case 10030018 -> new int[]{400031078};
            case 10030019 -> new int[]{400031038, 400031039, 400031040};
            case 10030022 -> new int[]{400031047, 400031049, 400031051};
            case 10040010 -> new int[]{400041095};
            case 10050027 -> new int[]{400051048};
            default -> new int[0];
        };
    }

    public static Map<Integer, Core> learned(Character chr) {
        Map<Integer, Core> result = new LinkedHashMap<>();
        if (chr == null || chr.getLevel() < 200 || chr.getJob() == null) return result;
        int job = groupForCharacter(chr.getJob().getId());
        Map<Integer, Integer> canonical = GROUPS.get(job);
        if (canonical == null) return result;
        // 旧版 083 快速转职曾将 15112 的 4 个技能发给 1112。
        // 仅兼容确实学过这些技能的魂骑士，不改变 282 的职业派发表。
        Map<Integer, Integer> group = canonical;
        if (job == 1112) {
            group = new LinkedHashMap<>(canonical);
            group.putAll(GROUPS.get(15112));
        }
        for (var entry : chr.getSkills().entrySet()) {
            Skill skill = entry.getKey();
            if (skill == null || entry.getValue() == null || entry.getValue().skillLevel <= 0
                    || entry.getValue().expiration > 0 && entry.getValue().expiration <= System.currentTimeMillis()) continue;
            for (var pair : group.entrySet()) {
                if (pair.getValue() != skill.getId() || skill.getMaxLevel() <= 0) continue;
                int limit = Math.min(30, skill.getMaxLevel());
                result.put(pair.getKey(), new Core(pair.getKey(), skill.getId(),
                        Math.min(limit, entry.getValue().skillLevel), limit));
            }
        }
        return result;
    }

    public static int skill(int job, int template) {
        return GROUPS.getOrDefault(job, Map.of()).getOrDefault(template, 0);
    }

    // vPoint.skill 采用 ceilingEntry(targetLevel)。本端一次确认只升一级。
    public static int cost(int targetLevel) {
        if (targetLevel < 1 || targetLevel > 30) return 0;
        return targetLevel == 1 ? 7 : targetLevel <= 10 ? 4 : targetLevel <= 20 ? 6 : 9;
    }

    static VCoreSkillEntry active(Core definition, int level) {
        return new VCoreSkillEntry(definition.template(), level, 0, definition.skill(), 0, 0, -1L, ACTIVE, -1, 0);
    }

    static int level(Core core, List<VCoreSkillEntry> rows) {
        int level = core.base();
        boolean found = false;
        for (VCoreSkillEntry row : rows) {
            if (row.getSlot() != ACTIVE || row.getVcoreid() != core.template()) continue;
            if (found || row.getSkill1() != core.skill() || row.getLevel() <= 0 || row.getLevel() > core.limit()) return -1;
            found = true;
            level = Math.max(level, row.getLevel());
        }
        return level;
    }
}
