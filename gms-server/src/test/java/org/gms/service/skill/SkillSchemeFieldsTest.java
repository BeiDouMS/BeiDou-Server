package org.gms.service.skill;

import org.gms.exception.BizException;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.math.BigInteger;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(OfflineGameContext.class)
class SkillSchemeFieldsTest {
    @Test
    void fieldBoundsMatchEveryRegisteredField() {
        Set<String> checked = new HashSet<>();
        check(checked, 0, Integer.MAX_VALUE, "damage", "fixdamage");
        check(checked, 0, 32767, "mpCon", "hpCon", "bulletConsume", "cooltime");
        check(checked, 1, 15, "attackCount", "mobCount");
        check(checked, 0, 15, "bulletCount");
        for (var skill : new int[]{23001000, 23101000, 5321012}) {
            assertThrows(BizException.class, () -> SkillSchemeFields.validate(skill, false, "bulletCount", 0));
            SkillSchemeFields.validate(skill, true, "bulletCount", 0);
            SkillSchemeFields.validate(skill, false, "bulletCount", 1);
        }
        SkillSchemeFields.validate(3011004, false, "bulletCount", 0);
        check(checked, -1, Integer.MAX_VALUE, "time");
        check(checked, -32768, 32767, "watk", "matk");
        check(checked, Integer.MIN_VALUE, Integer.MAX_VALUE, "x", "y");
        assertEquals(SkillFieldMeta.FIELDS.keySet(), checked);
        assertThrows(BizException.class, () -> SkillSchemeFields.validate("prop", 1));
        assertThrows(BizException.class, () -> SkillSchemeFields.validate(null, 0));
    }

    private static void check(Set<String> seen, int min, int max, String... fields) {
        for (String field : fields) {
            seen.add(field);
            SkillSchemeFields.validate(field, min);
            SkillSchemeFields.validate(field, max);
            if (min != Integer.MIN_VALUE) assertThrows(BizException.class,
                    () -> SkillSchemeFields.validate(field, min - 1));
            if (max != Integer.MAX_VALUE) assertThrows(BizException.class,
                    () -> SkillSchemeFields.validate(field, max + 1));
        }
    }

    @Test
    void integerInputsNeverRoundOrWrap() {
        assertEquals(Integer.MIN_VALUE, SkillSchemeFields.requireInt(-2147483648L));
        assertEquals(Integer.MAX_VALUE, SkillSchemeFields.requireInt(BigInteger.valueOf(Integer.MAX_VALUE)));
        assertEquals(Long.MAX_VALUE, SkillSchemeFields.requireSchemeId(Long.MAX_VALUE));
        for (Object value : new Object[]{null, 2147483648L, -2147483649L, "10", true, 1.5, Double.NaN,
                BigInteger.ONE.shiftLeft(65), new java.math.BigDecimal("1.1")}) {
            assertThrows(BizException.class, () -> SkillSchemeFields.requireInt(value));
        }
        assertThrows(BizException.class, () -> SkillSchemeFields.requireSchemeId(-1));
        assertThrows(BizException.class, () -> SkillSchemeFields.requireSchemeId(1.2));
    }

    @Test
    void comparePreviewAsJsonNumbersAndUnorderedObjectsWithoutCoercingText() {
        var diff = Map.of(7, Map.of(1, Map.of("damage", new Object[]{10, 12}, "x", new Object[]{-5, 0})));
        var preview = Map.of("7", Map.of("1", Map.of("x", List.of(-5, 0), "damage", List.of(10L, 12L))));
        SkillSchemeFields.verifyDiff(diff, preview);
        SkillSchemeFields.verifyDiff(diff, diff);
        SkillSchemeFields.verifyDiff(Map.of(), Map.of());
        for (Object stale : new Object[]{null, Map.of(), Map.of("7", Map.of("1", Map.of("damage", List.of(10, 12)))),
                Map.of("7", Map.of("1", Map.of("damage", List.of(11, 12), "x", List.of(-5, 0)))),
                Map.of("7", Map.of("1", Map.of("damage", List.of(10, 13), "x", List.of(-5, 0)))),
                Map.of("7", Map.of("1", Map.of("damage", List.of(10, "12"), "x", List.of(-5, 0))))}) {
            assertThrows(BizException.class, () -> SkillSchemeFields.verifyDiff(diff, stale));
        }
    }

    @Test
    void rejectMalformedChangesAndCapBatchBeforeExpandingRows() {
        var row = Map.of("skillId", 7, "level", 1, "field", "damage", "before", 2, "after", 3);
        assertEquals(2000, SkillSchemeFields.parseChanges(Collections.nCopies(2000, row)).size());
        for (Object value : new Object[]{null, "[]", List.of(), List.of(44), List.of(Map.of()),
                List.of(Map.of("skillId", 7, "level", 1, "field", "damage", "after", 3)),
                Collections.nCopies(2001, row)}) {
            assertThrows(BizException.class, () -> SkillSchemeFields.parseChanges(value));
        }
    }
}
