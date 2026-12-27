package org.gms.service.skill;

import org.gms.client.JobBooks282;
import org.gms.service.VCoreCatalog;
import org.gms.util.I18nUtil;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 技改编辑器的导航索引。只决定分组和显示转数，不改变创角、授予或施放权限。
 * 同一职业的 V 技能、HEXA 技能共用职业名，转数单列，避免六转也标为五转。
 */
public final class SkillTreeClassify {
    private SkillTreeClassify() {}

    private record Section(String group, int tier) {}

    private static final Map<Integer, Section> BOOKS = new HashMap<>();
    private static final Map<Integer, String> TERMINALS = new HashMap<>();
    private static final Map<Integer, Section> FIFTH = new HashMap<>();
    private static final Map<String, Integer> LABELS = new HashMap<>();

    static {
        // S9 终职、原有分组键，以及 VCoreCatalog.linked 中带子技能的核心。
        track(112, "hero", 10010001);
        track(122, "paladin");
        track(132, "darkknight");
        track(212, "fpArchMage");
        track(222, "ilArchMage");
        track(232, "bishop");
        track(312, "bowmaster");
        track(322, "marksman");
        track(332, "pathfinder", 10030018, 10030019, 10030022);
        track(412, "nightLord");
        track(422, "shadower");
        track(434, "dualBlade");
        track(512, "buccaneer");
        track(522, "corsair");
        track(532, "cannoneer");
        track(1112, "knights_warrior");
        track(1212, "knights_mage");
        track(1312, "knights_archer");
        track(1412, "knights_thief", 10040010);
        track(1512, "knights_pirate");
        track(2112, "aran", 10010010);
        track(2218, "evan", 10020015);
        track(2312, "mercedes");
        track(5112, "mihile");
        track(2512, "shade");
        track(2412, "phantom");
        track(2712, "luminous");
        track(3212, "battleMage");
        track(3312, "wildHunter");
        track(3512, "mechanic");
        track(3712, "blaster");
        track(3112, "demonSlayer");
        track(3122, "demonAvenger", 10010006);
        track(3612, "xenon");
        track(6112, "kaiser");
        track(6312, "kain");
        track(6412, "cadena");
        track(6512, "angelicBuster");
        track(15112, "adele");
        track(15212, "illium", 10020022);
        track(15412, "khali");
        track(15512, "ark", 10050027);
        track(14212, "kinesis");
        track(16212, "lara");
        track(16412, "hoyoung");
        track(16112, "ren");
        track(4112, "hayato");
        track(4212, "kanna");
        track(17212, "lynn");
        track(17512, "moXuan");
        track(10112, "zero");

        // 普通冒险家保留五大类。双刀和龙神按 GameConstants.JobProgression 折算。
        for (int family = 1; family <= 5; ++family) {
            books("adventure_" + family, 1, family * 100);
        }
        for (int second : new int[]{110, 120, 130, 210, 220, 230, 310, 320, 410, 420, 510, 520}) {
            for (int stage = 2; stage <= 4; ++stage) {
                books("adventure_" + second / 100, stage, second + stage - 2);
            }
        }
        books("dualBlade", 1, 430);
        books("dualBlade", 2, 431, 432);
        books("dualBlade", 3, 433);
        books("dualBlade", 4, 434);
        books("evan", 0, 2001);
        books("evan", 1, 2200);
        books("evan", 2, 2210, 2211, 2212);
        books("evan", 3, 2213, 2214, 2215);
        books("evan", 4, 2216, 2217, 2218);
        books("noblesse", 0, 1000);
        books("aran", 0, 2000);
        books("mercedes", 0, 2002);
        for (int terminal : new int[]{332, 532, 1112, 1212, 1312, 1412, 1512, 2112, 2312}) {
            String group = TERMINALS.get(terminal);
            books(group, 1, switch (terminal) {
                case 332 -> 301;
                case 532 -> 501;
                default -> terminal - 12;
            });
            for (int stage = 2; stage <= 4; ++stage) {
                books(group, stage, terminal - 4 + stage);
            }
        }

        // 多分支共享的新手卷只登记一次。特别是 3100 与 3101 同为一转。
        LABELS.put("resistance", 3000);
        LABELS.put("demon", 3001);
        for (var route : JobBooks282.routes()) {
            String group = TERMINALS.get(route.getLast());
            for (int stage = 0; stage < route.size(); ++stage) {
                int book = route.get(stage);
                books(switch (book) {
                    case 3000 -> "resistance";
                    case 3001 -> "demon";
                    default -> group;
                }, stage, book);
            }
        }
    }

    private static void books(String group, int tier, int... books) {
        for (int book : books) BOOKS.put(book, new Section(group, tier));
    }

    private static void track(int terminal, String group, int... linkedCores) {
        TERMINALS.put(terminal, group);
        LABELS.put(group, terminal);
        // 51 个终职的六转书号均为本服终职 + 2，含 2218 → 2220、434 → 436。
        // 整卷收录，保留 5341501 / 5341503 等无独立主动核心的演出项。
        books(group, 6, terminal + 2);
        Section fifth = new Section(group, 5);
        for (int id : VCoreCatalog.grantSkills(terminal)) FIFTH.put(id, fifth);
        for (int core : linkedCores) {
            for (int id : VCoreCatalog.linked(core)) FIFTH.put(id, fifth);
        }
    }

    private static Section classify(int skillId) {
        int book = skillId / 10000;
        if (book >= 40000 && book <= 40005) {
            Section exact = FIFTH.get(skillId);
            if (exact != null) return exact;
            return switch (book) {
                case 40001 -> new Section("v_warrior", 5);
                case 40002 -> new Section("v_mage", 5);
                case 40003 -> new Section("v_archer", 5);
                case 40004 -> new Section("v_thief", 5);
                case 40005 -> new Section("v_pirate", 5);
                default -> new Section("v_boost", 0);
            };
        }
        Section section = BOOKS.get(book);
        if (section != null) return section;
        if (book >= 9100 && book < 9200) return new Section("guild", 0);
        if (book >= 900 && book < 1000) return new Section("gm", 0);
        if (book < 100) return new Section("beginner", 0);
        return new Section("legacy_" + book / 100, 0);
    }

    public static String jobGroup(int skillId) {
        return classify(skillId).group();
    }

    /** 0 为新手或通用技能，1 至 6 为对应转数。 */
    public static int tier(int skillId) {
        return classify(skillId).tier();
    }

    public static String jobGroupLabel(String group) {
        Integer job = LABELS.get(group);
        if (job != null) return I18nUtil.getMessage("SkillTree.job." + job);
        return switch (group) {
            case "adventure_1" -> "冒险家·战士";
            case "adventure_2" -> "冒险家·法师";
            case "adventure_3" -> "冒险家·弓箭手";
            case "adventure_4" -> "冒险家·飞侠";
            case "adventure_5" -> "冒险家·海盗";
            case "v_warrior" -> "V矩阵·战士系";
            case "v_mage" -> "V矩阵·法师系";
            case "v_archer" -> "V矩阵·弓系";
            case "v_thief" -> "V矩阵·飞侠系";
            case "v_pirate" -> "V矩阵·海盗系";
            case "v_boost" -> "V核心强化(boost)";
            case "noblesse" -> "骑士团·新手";
            case "beginner" -> "新手";
            case "gm" -> "GM/管理员";
            case "guild" -> "公会技能";
            default -> "其他职业";
        };
    }

    public static Map<String, Object> meta(int id, String name, String desc, int maxLevel) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("name", name);
        m.put("desc", desc == null ? "" : desc);
        Section section = classify(id);
        m.put("jobGroup", section.group());
        m.put("jobLabel", jobGroupLabel(section.group()));
        m.put("tier", section.tier());
        m.put("maxLevel", maxLevel);
        return m;
    }
}
