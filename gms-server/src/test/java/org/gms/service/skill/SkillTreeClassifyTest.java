package org.gms.service.skill;

import org.gms.client.JobBooks282;
import org.gms.constants.HexaMatrixConstants;
import org.gms.service.VCoreCatalog;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkillTreeClassifyTest {
    private static void check(int skillId, String group, int tier) {
        assertEquals(group, SkillTreeClassify.jobGroup(skillId), () -> "group " + skillId);
        assertEquals(tier, SkillTreeClassify.tier(skillId), () -> "tier " + skillId);
    }

    @Test
    void modernArchersAndCannoneerKeepTheirOwnTabs() {
        int[][] books = {{301, 330, 331, 332}, {2300, 2310, 2311, 2312}, {501, 530, 531, 532}};
        String[] groups = {"pathfinder", "mercedes", "cannoneer"};
        for (int branch = 0; branch < books.length; branch++) {
            for (int stage = 0; stage < 4; stage++) {
                check(books[branch][stage] * 10000 + 1000, groups[branch], stage + 1);
            }
        }
        check(20021000, "mercedes", 0);
        check(3011004, "pathfinder", 1);
        check(23101000, "mercedes", 2);
        check(5321012, "cannoneer", 4);
        check(5341501, "cannoneer", 6);
        check(5341503, "cannoneer", 6);
    }

    @Test
    void originalBranchesIncludeAllFourStagesAndSharedSpecializations() {
        check(1001004, "adventure_1", 1);
        check(1301000, "adventure_1", 2);
        check(1311000, "adventure_1", 3);
        check(1321000, "adventure_1", 4);
        check(2301000, "adventure_2", 2);
        check(3111000, "adventure_3", 3);
        check(4221000, "adventure_4", 4);
        check(5101000, "adventure_5", 2);
        int[] blades = {1, 2, 2, 3, 4};
        for (int i = 0; i < blades.length; ++i) check((430 + i) * 10000, "dualBlade", blades[i]);
        check(20011000, "evan", 0);
        check(22001000, "evan", 1);
        for (int i = 0; i < 9; ++i) check((2210 + i) * 10000, "evan", 2 + i / 3);
        check(11101000, "knights_warrior", 2);
        check(12111000, "knights_mage", 3);
        check(13121000, "knights_archer", 4);
        check(21121000, "aran", 4);
    }

    @Test
    void allOrdinaryBooksUseTheirActualStageWithoutStealingSharedBeginners() {
        Set<String> names = new HashSet<>();
        for (var route : JobBooks282.routes()) {
            String branch = SkillTreeClassify.jobGroup(route.getLast() * 10000);
            assertTrue(names.add(branch));
            for (int stage = 0; stage < route.size(); ++stage) {
                int book = route.get(stage);
                String group = switch (book) {
                    case 3000 -> "resistance";
                    case 3001 -> "demon";
                    default -> branch;
                };
                check(book * 10000 + 1001, group, stage);
            }
        }
        assertEquals(28, names.size());
        check(31010001, "demonAvenger", 1);
        check(31101000, "demonSlayer", 2);
        check(41101000, "hayato", 2);
        check(51101000, "mihile", 2);
        check(162121000, "lara", 4);
    }

    @Test
    void allFifthAndSixthJobsUseTheSameClassWithoutReclassifyingSharedVolumes() {
        Set<Integer> terminals = new HashSet<>(Set.of(112, 122, 132, 212, 222, 232, 312, 322, 332,
                412, 422, 434, 512, 522, 532, 1112, 1212, 1312, 1412, 1512, 2112, 2218, 2312));
        for (var route : JobBooks282.routes()) terminals.add(route.getLast());
        Set<String> groups = new HashSet<>();
        Set<Integer> mains = new HashSet<>();
        for (int terminal : terminals) {
            int[] skills = VCoreCatalog.grantSkills(terminal);
            assertEquals(4, skills.length);
            String group = SkillTreeClassify.jobGroup(skills[0]);
            assertTrue(groups.add(group));
            for (int skill : skills) {
                check(skill, group, 5);
                assertTrue(mains.add(skill));
            }
            int hexa = (terminal + 2) * 10000 + 1500;
            assertTrue(HexaMatrixConstants.activeCoreId(hexa) > 0);
            check(hexa, group, 6);
            if (terminal >= 332 && terminal != 412 && terminal != 422 && terminal != 512 && terminal != 522) {
                check(terminal * 10000 + 1000, group, 4);
            }
        }
        assertEquals(204, mains.size());
        assertEquals(51, groups.size());
        int active = 0;
        for (int core = 10000000; core <= 10000102; ++core) {
            int id = HexaMatrixConstants.getPrimaryConnectSkill(core);
            if (id == 0) continue;
            int first = id / 10000 * 10000 + 1500;
            check(id, SkillTreeClassify.jobGroup(first), 6);
            active++;
        }
        assertEquals(102, active);
        check(400011002, "hero", 5);
        check(400020046, "evan", 5);
        check(400031078, "pathfinder", 5);
        check(400051048, "ark", 5);
        check(400000001, "v_boost", 0);
        check(400031999, "v_archer", 5);
        check(91001000, "guild", 0);
        check(9001000, "gm", 0);
        check(1000, "beginner", 0);
        var meta = SkillTreeClassify.meta(5341502, "test", null, 30);
        assertNotNull(meta.get("jobLabel"));
        assertEquals("cannoneer", meta.get("jobGroup"));
        assertEquals(6, meta.get("tier"));
        assertEquals(30, meta.get("maxLevel"));
        assertEquals("", meta.get("desc"));
    }
}
