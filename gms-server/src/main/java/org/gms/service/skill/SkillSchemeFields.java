package org.gms.service.skill;

import org.gms.client.MercedesTraining;
import org.gms.exception.BizException;
import org.gms.util.I18nUtil;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 草稿、单条兼容接口与发布共用同一字段范围。先验证再缩窄，禁止 JSON 小数被静默截断。 */
public final class SkillSchemeFields {
    static final int MAX_CHANGES = 2000;

    private SkillSchemeFields() {}

    public record Change(int skillId, int level, String field, Integer before, int after) {}

    public static BizException error(String key, Object... args) {
        return new BizException(I18nUtil.getMessage("SkillScheme." + key, args));
    }

    private static long integer(Object value) {
        if (value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long) {
            return ((Number) value).longValue();
        }
        if (value instanceof BigInteger big && big.bitLength() < Long.SIZE) return big.longValue();
        throw error("invalidInteger");
    }

    public static int requireInt(Object value) {
        long result = integer(value);
        if (result < Integer.MIN_VALUE || result > Integer.MAX_VALUE) throw error("invalidInteger");
        return (int) result;
    }

    public static long requireSchemeId(Object value) {
        long id = integer(value);
        if (id <= 0) throw error("invalidScheme");
        return id;
    }

    public static long requireActiveId(Object value) {
        long id = integer(value);
        if (id < 0) throw error("invalidPreview");
        return id;
    }

    public static void validate(int skillId, boolean hasAttackCount, String field, int value) {
        // 两个技能在没有 attackCount 时以发射数作为命中段数。083 的段数字段只有四位。
        if (!hasAttackCount && (MercedesTraining.ranged(skillId) || skillId == 5321012)
                && "bulletCount".equals(field) && value == 0) {
            throw error("invalidFieldValue", field, value);
        }
        validate(field, value);
    }

    public static void validate(String field, int value) {
        boolean valid = switch (field) {
            case "damage", "fixdamage" -> value >= 0;
            case "mpCon", "hpCon", "bulletConsume", "cooltime" -> value >= 0 && value <= Short.MAX_VALUE;
            case "attackCount", "mobCount" -> value >= 1 && value <= 15;
            case "bulletCount" -> value >= 0 && value <= 15;
            case "time" -> value >= -1;
            case "matk", "watk" -> value >= Short.MIN_VALUE && value <= Short.MAX_VALUE;
            case "x", "y" -> true;
            case null, default -> false;
        };
        if (!valid) throw error("invalidFieldValue", field, value);
    }

    /** GET diff 的 JSON 对象键为字符串，变更对为数组。比较键集合及原值、新值，与顺序无关。 */
    public static void verifyDiff(Map<Integer, Map<Integer, Map<String, Object[]>>> actual, Object expectedDiff) {
        if (!sameDiff(actual, expectedDiff)) throw error("stalePreview");
    }

    private static boolean sameDiff(Object current, Object preview) {
        if (current instanceof Map<?, ?> rows) {
            if (!(preview instanceof Map<?, ?> expected) || rows.size() != expected.size()) return false;
            for (var entry : rows.entrySet()) {
                Object key = entry.getKey();
                Object value = expected.get(key.toString());
                if (value == null && key instanceof Integer) value = expected.get(key);
                if (!sameDiff(entry.getValue(), value)) return false;
            }
            return true;
        }
        if (!(current instanceof Object[] pair) || pair.length != 2) return false;
        if (preview instanceof Object[] array) preview = java.util.Arrays.asList(array);
        if (!(preview instanceof List<?> expected) || expected.size() != 2) return false;
        for (int i = 0; i < 2; i++) {
            if (!(pair[i] instanceof Number) || !(expected.get(i) instanceof Number)
                    || requireInt(pair[i]) != requireInt(expected.get(i))) return false;
        }
        return true;
    }

    public static List<Change> parseChanges(Object data) {
        if (!(data instanceof List<?> rows) || rows.isEmpty() || rows.size() > MAX_CHANGES) {
            throw error("invalidBatch");
        }
        var changes = new ArrayList<Change>(rows.size());
        for (Object raw : rows) {
            if (!(raw instanceof Map<?, ?> row) || !(row.get("field") instanceof String key)) {
                throw error("invalidBatch");
            }
            changes.add(new Change(requireInt(row.get("skillId")), requireInt(row.get("level")), key,
                    requireInt(row.get("before")), requireInt(row.get("after"))));
        }
        return changes;
    }
}
