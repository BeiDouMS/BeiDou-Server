package org.gms.client;

import org.gms.provider.Data;
import org.gms.provider.wz.DataType;
import org.gms.server.StatEffect;
import org.gms.server.life.Element;

import java.awt.Point;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;

/** 282 战神学习链。083 的 21120002 仍是超摆，比耀德以已接入的首击号持有等级。 */
public final class AranTraining {
    private AranTraining() {}

    public static final int SMASH = 21001010;
    public static final int COMBO = 21100019, BEYOND_I = 21101004;
    public static final int RUSH = 21110016, BEYOND_II = 21110031;
    public static final int MAXIMUM = 21120003, BEYOND_III = 21121022, HYPER = 21120064;
    private record Rule(int cap, int source, int required, String name, String description) {}

    private static final Map<Integer, Rule> BOOK = Map.of(
            SMASH, new Rule(15, 0, 0, "粉碎震撼", "使用矛攻击前方至多6个目标，每个目标受到2次伤害。"),
            COMBO, new Rule(19, SMASH, 15, "连击能力", "粉碎震撼达到15级后可学。命中后累积连击。"),
            BEYOND_I, new Rule(20, COMBO, 1, "比耀德Ⅰ", "连击能力达到1级后可学。比耀德Ⅱ的前置。"),
            RUSH, new Rule(20, COMBO, 19, "斗气爆发", "连击能力达到19级后可学。连击达到1000后进入斗气状态。"),
            BEYOND_II, new Rule(20, BEYOND_I, 20, "比耀德Ⅱ", "比耀德Ⅰ达到20级后可学。比耀德Ⅲ的前置。"),
            MAXIMUM, new Rule(30, RUSH, 20, "斗气巅峰", "斗气爆发达到20级后可学。在斗气状态下主动施放。"),
            BEYOND_III, new Rule(30, BEYOND_II, 20, "比耀德Ⅲ", "比耀德Ⅱ达到20级后可学。连续使用同一按键发动三段攻击。"),
            HYPER, new Rule(1, 0, 0, "斗气延长", "180级四转战神可领取一次。斗气持续时间延长5秒，不消耗普通技能点。"));

    public static boolean derived(int id) {
        return id == 21121016 || id == 21121017;
    }

    public static boolean governs(int id) {
        return BOOK.containsKey(id);
    }

    public static boolean fixedMastery(int id) {
        return id == MAXIMUM || id == BEYOND_III;
    }

    public static int limit(int id, int maximum) {
        return Math.min(BOOK.get(id).cap, maximum);
    }

    public static boolean requirementsMet(int job, int id, IntUnaryOperator learned) {
        Rule rule = BOOK.get(id);
        if (rule == null || id == HYPER || !(job == 2100 || job == 2110 || job == 2111 || job == 2112)
                || job < id / 10000) return false;
        return rule.source == 0 || learned.applyAsInt(rule.source) >= rule.required;
    }

    /** 调用方持有客户端锁。独立的 180 级领取资格，已有等级本身就是领取记录。 */
    public static boolean claimHyper(Character player, Skill skill) {
        if (skill == null || skill.getId() != HYPER || skill.getMaxLevel() < 1
                || player.getJob() != Job.ARAN4 || player.getLevel() < 180 || player.learnedSkillRank(HYPER) != 0)
            return false;
        player.changeSkillLevel(skill, (byte) 1, Math.max(1, player.getMasterLevel(skill)), -1L);
        return true;
    }

    static String name(int id) {
        Rule rule = BOOK.get(id);
        return rule == null ? null : rule.name;
    }

    static String description(int id) {
        Rule rule = BOOK.get(id);
        return rule == null ? null : rule.description;
    }

    /** 21001010 走普通近战动作、目标、消耗与命中路径，已有完整模板优先。 */
    static void register(Map<Integer, Skill> skills) {
        Skill old = skills.get(SMASH);
        if (old != null && old.getMaxLevel() > 0) return;
        var smash = new Skill(SMASH);
        smash.setElement(Element.NEUTRAL);
        smash.setAction(true);
        for (int rank = 1; rank <= BOOK.get(SMASH).cap; ++rank) {
            var level = new Node(String.valueOf(rank), null, List.of(
                    new Node("mpCon", 2 + rank / 5, List.of()), new Node("damage", 60 + 6 * rank, List.of()),
                    new Node("x", 25, List.of()), new Node("attackCount", 2, List.of()), new Node("mobCount", 6, List.of()),
                    new Node("lt", new Point(-200, -175), List.of()), new Node("rb", new Point(30, 50), List.of())));
            smash.addLevelEffect(StatEffect.loadSkillEffectFromData(level, SMASH, false));
        }
        skills.put(SMASH, smash);
    }

    private record Node(String name, Object value, List<Data> children) implements Data {
        @Override public String getName() { return name; }
        @Override public Data getParent() { return null; }
        @Override public DataType getType() { return value == null ? DataType.PROPERTY : value instanceof Point ? DataType.VECTOR : DataType.INT; }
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
