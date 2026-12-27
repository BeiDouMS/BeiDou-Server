package org.gms.client;

import org.gms.constants.skills.NightWalker;
import org.gms.provider.Data;
import org.gms.provider.wz.DataType;
import org.gms.server.StatEffect;
import org.gms.server.life.Element;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;

/** 282 夜行者技能书。模板全服共享，学习等级只来自角色原有的 SP 技能记录。 */
public final class NightWalkerTraining {
    private NightWalkerTraining() {}

    public static final int ELEMENT = 14001021;
    public static final int DARK_I = 14100026, DARK_II = 14110028, DARK_III = 14120007;
    public static final int BAT_I = 14100027, BAT_II = 14110029, BAT_III = 14120008;
    private record Rule(int cap, int source, int required) {}

    // 14001027 的开关沿用 083 黑暗精灵的实际 20 级，不新增第二份可加点的召唤。
    private static final Map<Integer, Rule> RULES = Map.of(
            ELEMENT, new Rule(10, 0, 0),
            NightWalker.DARKNESS, new Rule(20, ELEMENT, 1),
            DARK_I, new Rule(10, ELEMENT, 10),
            BAT_I, new Rule(20, NightWalker.DARKNESS, 20),
            DARK_II, new Rule(10, DARK_I, 10),
            BAT_II, new Rule(20, BAT_I, 20),
            DARK_III, new Rule(10, DARK_II, 10),
            BAT_III, new Rule(30, BAT_II, 20));

    public static boolean governs(int id) {
        return RULES.containsKey(id);
    }

    public static boolean fixedMastery(int id) {
        return id == DARK_III || id == BAT_III;
    }

    public static int limit(int id, int templateMax) {
        Rule rule = RULES.get(id);
        return rule == null ? templateMax : Math.min(rule.cap, templateMax);
    }

    private static boolean reached(int job, int id) {
        return (job == 1400 || job == 1410 || job == 1411 || job == 1412) && id / 10000 <= job;
    }

    /** 不回写旧存档、不过滤已有合法等级。装备、核心加成和别的技能不再折算。 */
    public static int rank(Character owner, int id) {
        if (!governs(id) || !reached(owner.getJob().getId(), id)) return 0;
        return Math.clamp(owner.learnedSkillRank(id), 0, RULES.get(id).cap);
    }

    /** from=0 为普通加点。洗点须按扣减后的前置检查目标，并且不能拆掉已学下游的前置。 */
    public static boolean canSpend(int job, int from, int to, IntUnaryOperator learned) {
        if (from == to || governs(from) && !reached(job, from) || governs(to) && !reached(job, to)) return false;
        Rule target = RULES.get(to);
        if (target != null) {
            int rank = learned.applyAsInt(to);
            if (rank < 0 || rank >= target.cap) return false;
            if (target.source != 0 && learned.applyAsInt(target.source) - (from == target.source ? 1 : 0) < target.required)
                return false;
        }
        if (from == 0) return true;
        for (var entry : RULES.entrySet()) {
            var rule = entry.getValue();
            if (rule.source == from && learned.applyAsInt(entry.getKey()) > 0
                    && learned.applyAsInt(from) <= rule.required) return false;
        }
        return true;
    }

    static String name(int id) {
        return switch (id) {
            case ELEMENT -> "元素·暗黑";
            case DARK_I -> "暗黑调滤Ⅰ";
            case DARK_II -> "暗黑调滤Ⅱ";
            case BAT_I -> "蝙蝠交流Ⅰ";
            case BAT_II -> "蝙蝠交流Ⅱ";
            default -> null;
        };
    }

    static String description(int id) {
        return switch (id) {
            case ELEMENT -> "飞镖命中有20%几率叠加暗黑标记，最多2层。标记持续15秒，每秒造成伤害并使你无视目标部分防御。";
            case DARK_I -> "元素·暗黑达到10级后可学。增加标记概率、伤害与无视防御，每个目标可多叠加1层。";
            case DARK_II -> "暗黑调滤Ⅰ达到10级后可学。继续提高暗黑标记的概率、伤害、层数与无视防御。";
            case BAT_I -> "黑暗精灵达到20级后可学。提高暗影蝙蝠的伤害和出击概率，额外增加1只召唤上限和1次弹跳。";
            case BAT_II -> "蝙蝠交流Ⅰ达到20级后可学。提高蝙蝠伤害、上限及弹跳次数。每第5只暗影蝙蝠强化，命中时引发爆炸。";
            default -> null;
        };
    }

    // 只补本服缺失的五个模板。后续若已有完整资源，保留原对象及其等级表。
    static void register(Map<Integer, Skill> skills) {
        for (int id : new int[]{ELEMENT, DARK_I, BAT_I, DARK_II, BAT_II}) {
            var existing = skills.get(id);
            if (existing != null && existing.getMaxLevel() > 0) continue;
            var template = new Skill(id);
            template.setElement(Element.DARKNESS);
            for (int lv = 1; lv <= RULES.get(id).cap; ++lv) {
                template.addLevelEffect(StatEffect.loadVSkillEffectFromCommon(common(id, lv), id, lv, false));
            }
            skills.put(id, template);
        }
    }

    // 将本机 282 common 的逐级整数值交给现有 StatEffect 装载器，不注册额外施放或伤害入口。
    private static Data common(int id, int lv) {
        Map<String, Integer> values = switch (id) {
            case ELEMENT -> Map.of("prop", 20, "x", 2, "y", (lv + 2) / 3, "dot", 50 + 3 * lv,
                    "dotTime", 15, "dotInterval", 1);
            case DARK_I, DARK_II -> Map.of("prop", (lv + 1) / 2, "x", 1, "y", 1,
                    "dot", (id == DARK_I ? 4 : 5) * lv);
            case BAT_I -> Map.of("x", 0, "y", 1, "damage", 40 + 4 * lv, "mobCount", 1, "prop", 20);
            case BAT_II -> Map.ofEntries(Map.entry("x", 0), Map.entry("y", 1), Map.entry("damage", 50 + 5 * lv),
                    Map.entry("mobCount", 1), Map.entry("z", 5), Map.entry("u", 320 + 5 * lv), Map.entry("u2", 6),
                    Map.entry("q", 100 + 2 * lv), Map.entry("q2", 3), Map.entry("v", 3),
                    Map.entry("v2", 35), Map.entry("subTime", 50));
            default -> throw new IllegalArgumentException(Integer.toString(id));
        };
        return new Node("common", null, values.entrySet().stream()
                .<Data>map(e -> new Node(e.getKey(), e.getValue(), List.of())).toList());
    }

    private record Node(String name, Integer value, List<Data> children) implements Data {
        @Override public String getName() { return name; }
        @Override public Data getParent() { return null; }
        @Override public DataType getType() { return value == null ? DataType.PROPERTY : DataType.INT; }
        @Override public Object getData() { return value; }
        @Override public List<Data> getChildren() { return children; }
        @Override public Iterator<Data> iterator() { return children.iterator(); }
        @Override public Data getChildByPath(String path) {
            for (var node : children) if (node.getName().equals(path)) return node;
            return null;
        }
        @Override public String getAttributeValue(String key) {
            if ("name".equals(key)) return name;
            return "value".equals(key) && value != null ? value.toString() : null;
        }
    }
}
