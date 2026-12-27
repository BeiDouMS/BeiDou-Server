package org.gms.client;

import org.gms.support.OfflineSkillContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.awt.Point;
import java.awt.Rectangle;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(OfflineSkillContext.class)
class VSkillPrerequisitesTest {
    @Test
    void installMissingAndEmptyWithoutTouchingExistingOrUnrelatedSkills() {
        var book = new HashMap<Integer, Skill>();
        var empty = new Skill(21121022);
        var unrelated = new Skill(21120002);
        book.put(21121022, empty);
        book.put(21120002, unrelated);
        VSkillPrerequisites.register(book);
        assertSame(unrelated, book.remove(21120002));
        assertNotSame(empty, book.get(21121022));
        var expected = Map.ofEntries(Map.entry(11001024, 10), Map.entry(11001025, 10),
                Map.entry(21100019, 19), Map.entry(21101004, 20), Map.entry(21110016, 20),
                Map.entry(21110031, 20), Map.entry(21120003, 30), Map.entry(21120064, 1),
                Map.entry(21121016, 30), Map.entry(21121017, 30), Map.entry(21121022, 30),
                Map.entry(101110205, 20));
        assertEquals(expected.keySet(), book.keySet());
        expected.forEach((id, cap) -> {
            var skill = book.get(id);
            assertEquals(cap.intValue(), skill.getMaxLevel());
            for (int lv = 1; lv <= cap; ++lv) {
                var effect = skill.getBaseEffect(lv);
                assertEquals(id.intValue(), effect.getSourceId());
                if (!effect.hasBoundingBox()) assertEquals(lv, effect.getLevel());
                else assertEquals(5, effect.getAttackCount());
            }
        });
        var preloaded = new Skill(21121022);
        preloaded.addLevelEffect(book.get(21121022).getBaseEffect(1));
        book.put(21121022, preloaded);
        var before = Map.copyOf(book);
        VSkillPrerequisites.register(book);
        before.forEach((id, value) -> assertSame(value, book.get(id)));
    }

    @Test
    void allBeyonderFormsRetainBothFacingsDamageAndCosts() {
        var book = new HashMap<Integer, Skill>();
        VSkillPrerequisites.register(book);
        for (int id : new int[]{21121022, 21121016, 21121017}) {
            for (int lv = 1; lv <= 30; ++lv) {
                var e = book.get(id).getBaseEffect(lv);
                assertEquals(290 + 4 * lv, e.getDamage());
                assertEquals(30 + lv / 3, e.getMpCon());
                assertEquals(5, e.getAttackCount());
                assertEquals(6, e.getMobCount());
                assertEquals(new Rectangle(-350, -200, 475, 320), e.calculateBoundingBox(new Point(100, 50), true));
                assertEquals(new Rectangle(75, -200, 475, 320), e.calculateBoundingBox(new Point(100, 50), false));
            }
        }
    }

    @Test
    void stancesComboAndTimeForceHaveTheirOwnRanks() {
        var book = new HashMap<Integer, Skill>();
        VSkillPrerequisites.register(book);
        assertEquals(51, book.get(11001024).getBaseEffect(1).getY());
        assertEquals(55, book.get(11001024).getBaseEffect(10).getY());
        assertEquals(2, book.get(21100019).getBaseEffect(19).getY());
        assertEquals(115, book.get(21101004).getBaseEffect(20).getDamage());
        assertEquals(205, book.get(21110031).getBaseEffect(20).getY());
        assertEquals(120, book.get(21120003).getBaseEffect(30).getCooldown());
        assertEquals(30, book.get(101110205).getBaseEffect(20).getX());
        assertEquals(25, book.get(101110205).getBaseEffect(20).getY());
    }
}
