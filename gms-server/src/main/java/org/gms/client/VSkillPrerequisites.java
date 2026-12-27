package org.gms.client;

import org.gms.provider.Data;
import org.gms.provider.wz.DataType;
import org.gms.server.StatEffect;
import org.gms.server.life.Element;

import java.awt.Point;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/** 供五转机制检查的低转技能。只补缺失、无等级的模板，不发放等级或替换原有生效模板。 */
final class VSkillPrerequisites {
    private VSkillPrerequisites() {}

    static void register(Map<Integer, Skill> skills) {
        for (int id : new int[]{11001024, 11001025, 21100019, 21101004, 21110016, 21110031,
                21120003, 21120064, 21121016, 21121017, 21121022, 101110205}) {
            var old = skills.get(id);
            if (old != null && old.getMaxLevel() > 0) continue;
            int cap = switch (id) {
                case 11001024, 11001025 -> 10;
                case 21100019 -> 19;
                case 21120064 -> 1;
                case 21120003, 21121016, 21121017, 21121022 -> 30;
                default -> 20;
            };
            var template = new Skill(id);
            template.setElement(Element.NEUTRAL);
            for (int lv = 1; lv <= cap; ++lv) {
                Data data = common(id, lv);
                // 低转攻击走旧逐级装载器。common 装载器仅为部分职业解析矩形。
                template.addLevelEffect(data.getChildByPath("lt") != null
                        ? StatEffect.loadSkillEffectFromData(data, id, false)
                        : StatEffect.loadVSkillEffectFromCommon(data, id, lv, false));
            }
            skills.put(id, template);
        }
    }

    // TMS 282.5 common，按正整数等级展开。攻击范围使用朝左的原始矩形。
    private static Data common(int id, int lv) {
        Map<String, Object> values = switch (id) {
            case 11001024 -> Map.of("indieCr", lv, "x", 2, "y", 50 + (lv + 1) / 2);
            case 11001025 -> Map.of("indiePMdR", 5 + lv / 2, "indieBooster", -1);
            case 21100019 -> Map.of("x", 10, "y", 1 + lv / 19, "w", 1 + lv / 9,
                    "stanceProp", 12 + 2 * lv, "cr", 1 + lv, "u", 5, "v", 30, "z", 0, "u2", 50);
            case 21101004 -> Map.of("damage", 75 + 2 * lv, "mpCon", 15 + lv / 4, "attackCount", 5,
                    "mobCount", 6, "lt", new Point(-300, -180), "rb", new Point(20, 60), "cr", 30);
            case 21110016 -> Map.of("time", 15, "v", 7, "q", 230 + 6 * lv, "s", 2);
            case 21110031 -> Map.of("x", 22 + lv / 6, "y", 165 + 2 * lv, "z", 6, "w", 5,
                    "u", 165 + 2 * lv, "v", 5, "cr", 60);
            case 21120003 -> Map.of("time", 2 + lv / 10, "cooltime", 120, "v", 12,
                    "v2", 350 + 10 * lv, "v3", 10, "q", 50 + 9 * lv, "u", 10);
            case 21120064 -> Map.of("time", 5);
            case 21121016, 21121017, 21121022 -> Map.of("damage", 290 + 4 * lv, "mpCon", 30 + lv / 3,
                    "attackCount", 5, "mobCount", 6, "cr", 100, "ignoreMobpdpR", 30,
                    "lt", new Point(-450, -250), "rb", new Point(25, 70));
            case 101110205 -> Map.of("x", 10 + lv, "y", 5 + lv, "z", 5 + lv / 4);
            default -> throw new IllegalArgumentException(Integer.toString(id));
        };
        return new Node("common", null, values.entrySet().stream()
                .<Data>map(e -> new Node(e.getKey(), e.getValue(), List.of())).toList());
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
