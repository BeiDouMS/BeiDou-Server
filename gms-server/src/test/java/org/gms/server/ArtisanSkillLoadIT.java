package org.gms.server;

import org.gms.client.SkillFactory;
import org.gms.service.VCoreCatalog;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Isolated JVM integration test. Loads the real selected WZ directory without a running channel. */
class ArtisanSkillLoadIT {
    @Test void templates() {
        SkillFactory.loadAllSkills();
        verify282Templates();
        int[] vSkills = {
            400007002, 400007003, 400007005, 400007006, 400007007, 400007008, 400007010,
            400007011, 400007013, 400007014, 400007015, 400007016, 400007017, 400007102,
            400007103, 400007104, 400007106, 400007107, 400011001, 400011027, 400011073,
            400011124, 400011003, 400011052, 400011072, 400011131, 400011004, 400011054,
            400011068, 400011047, 400011142, 400011055, 400011088, 400011048, 400011144,
            400011146, 400011031, 400010070, 400011121, 400011015, 400011039, 400011098,
            400011134, 400011002, 400021001, 400021028, 400021066, 400021101, 400021002,
            400021030, 400021067, 400021094, 400021003, 400021032, 400021070, 400021086,
            400021004, 400021042, 400021072, 400021092, 400021012, 400021046, 400020046,
            400020051, 400021073, 400021095, 400031002, 400031020, 400031028, 400031053,
            400031006, 400031015, 400031025, 400031055, 400031003, 400031022, 400031030,
            400031058, 400041001, 400041020, 400041038, 400041061, 400041002, 400041025,
            400041039, 400041069, 400041006, 400041021, 400041042, 400041075, 400041008,
            400041028, 400041095, 400041037, 400041059, 400051002, 400051015, 400051042,
            400051070, 400051006, 400051021, 400051040, 400051073, 400051007, 400051016,
            400051044, 400051058, 400051008, 400051024, 400051038, 400051074
        };
        for (int id : vSkills) {
            var skill = SkillFactory.getSkill(id);
            assertNotNull(skill, Integer.toString(id));
            assertTrue(skill.getMaxLevel() > 0,"no usable level " + id);
        }
        for (int id : new int[]{80001267, 80001268, 80001269, 80001273, 80001274, 80001281, 80001282, 80001321, 80001339, 80001340, 80001684, 80001694, 80001797, 80001799, 80001800, 80001801, 80001802, 80001804, 80001805, 80001696, 80001697, 80011338}) {
            var active = SkillFactory.getSkill(id);
            assertNotNull(active, Integer.toString(id));
            assertTrue(active.getMaxLevel() >= 1, "no soul " + id);
        }
        for (int id : new int[]{80001756,80001757,80001762,80001878,80002888,80002889,80002890,80003910,80003912})
            assertNotNull(SkillFactory.getSkill(id), "rune template "+id);
        assertEquals(120000,SkillFactory.getSkill(80001696).getEffect(1).getDuration());
        assertEquals(120000,SkillFactory.getSkill(80001697).getEffect(1).getDuration());
        assertEquals(180000, SkillFactory.getSkill(80002280).getEffect(1).getDuration());
        assertEquals(10000, SkillFactory.getSkill(80001805).getEffect(1).getDuration());
        assertTrue(SkillFactory.getSkill(400011142).isNotCooltimeReset());
    }

    // Independent snapshot of 282.5 V templates, including jobs not selectable on the 083 client.
    // Keep the older soul, rune, cooldown and playable job assertions above.
    private void verify282Templates() {
        int[] jobs = {
            112, 122, 132, 212, 222, 232, 312, 322, 332, 412, 422,
            434, 512, 522, 532, 1112, 1212, 1312, 1412, 1512, 2112, 2217,
            2312, 2412, 2512, 2712, 3112, 3122, 3212, 3312, 3512, 3612, 3712,
            4112, 4212, 5112, 6112, 6312, 6412, 6512, 10112, 14212, 15112, 15212,
            15412, 15512, 16112, 16212, 16412, 17212, 17512
        };
        Set<Integer> active = new HashSet<>();
        for (int job : jobs) {
            int[] primary = VCoreCatalog.grantSkills(job == 2217 ? 2218 : job);
            assertEquals(4, primary.length, "job " + job);
            for (int id : primary) {
                assertTrue(active.add(id), "duplicate main " + id);
            }
        }
        int[] linkedCores = {
            10010001, 10010006, 10010010, 10020015, 10020022, 10030018, 10030019,
            10030022, 10040010, 10050027
        };
        assertEquals(204, active.size());
        for (int core : linkedCores) {
            for (int child : VCoreCatalog.linked(core)) {
                assertTrue(active.add(child), "duplicate linked " + child);
            }
        }
        assertEquals(219, active.size());

        int[][] ranges = {
            {400010000, 400010000}, {400010010, 400010010}, {400010028, 400010028}, {400010070, 400010070},
            {400010164, 400010164}, {400011000, 400011015}, {400011017, 400011019}, {400011021, 400011029},
            {400011031, 400011032}, {400011035, 400011050}, {400011052, 400011061}, {400011065, 400011069},
            {400011072, 400011085}, {400011087, 400011163}, {400020046, 400020046}, {400020051, 400020051},
            {400020106, 400020106}, {400021000, 400021007}, {400021012, 400021047}, {400021049, 400021049},
            {400021052, 400021052}, {400021054, 400021063}, {400021066, 400021073}, {400021077, 400021079},
            {400021082, 400021089}, {400021092, 400021095}, {400021099, 400021099}, {400021101, 400021103},
            {400021105, 400021105}, {400021111, 400021131}, {400021134, 400021134}, {400021136, 400021141},
            {400021150, 400021151}, {400021154, 400021167}, {400030002, 400030002}, {400031000, 400031004},
            {400031006, 400031011}, {400031015, 400031018}, {400031020, 400031025}, {400031028, 400031031},
            {400031034, 400031045}, {400031047, 400031051}, {400031053, 400031059}, {400031061, 400031069},
            {400031071, 400031078}, {400040000, 400040000}, {400040006, 400040006}, {400041000, 400041015},
            {400041017, 400041029}, {400041031, 400041096}, {400051000, 400051033}, {400051035, 400051036},
            {400051038, 400051050}, {400051052, 400051081}, {400051084, 400051084}, {400051086, 400051089},
            {400051093, 400051098}, {400051100, 400051103}, {400051334, 400051334}
        };
        Set<Integer> all = new HashSet<>();
        for (int[] range : ranges) {
            for (int id = range[0]; id <= range[1]; id++) {
                assertTrue(all.add(id));
            }
        }
        assertEquals(547, all.size());
        assertTrue(all.containsAll(active));
        int[] hidden = {
            400001022, 400001047, 400001048, 400001049, 400010028, 400011007, 400011008, 400011009,
            400011013, 400011014, 400011018, 400011019, 400011040, 400011041, 400011042, 400011046,
            400011056, 400011069, 400011078, 400011080, 400011081, 400011082, 400011085, 400011089,
            400011092, 400011093, 400011094, 400011095, 400011096, 400011097, 400011099, 400011102,
            400011111, 400011113, 400011114, 400011115, 400011125, 400011126, 400011132, 400011140,
            400011151, 400011152, 400011154, 400011155, 400011158, 400011162, 400021007, 400021013,
            400021014, 400021015, 400021088, 400021089, 400021113, 400021124, 400021125, 400021126,
            400021127, 400021128, 400021162, 400030002, 400031008, 400031009, 400031010, 400031016,
            400031018, 400031029, 400031035, 400031054, 400031056, 400031064, 400040006, 400041003,
            400041004, 400041005, 400041019, 400041026, 400041043, 400041045, 400041046, 400041053,
            400041056, 400041062, 400041070, 400041071, 400041072, 400041073, 400041076, 400041077,
            400041078, 400041079, 400041092, 400041094, 400051003, 400051039, 400051045, 400051081,
            400051101
        };
        Set<Integer> children = new HashSet<>();
        for (int id : hidden) {
            assertTrue(children.add(id));
        }
        assertEquals(97, children.size());
        all.addAll(children); // 93 in class ranges and 4 in 40000.
        assertEquals(551, all.size());

        int[] special = {
            400007002, 400007003, 400007005, 400007006, 400007007, 400007008, 400007010, 400007011,
            400007013, 400007014, 400007015, 400007016, 400007017, 400007102, 400007103, 400007104,
            400007106, 400007107
        };
        for (int id : special) {
            assertTrue(all.add(id));
        }
        assertEquals(569, all.size());
        int levels = 0;
        int resetBlocked = 0;
        for (int id : all) {
            var skill = SkillFactory.getSkill(id);
            assertNotNull(skill, "template " + id);
            assertTrue(skill.getMaxLevel() > 0, "no levels " + id);
            levels += skill.getMaxLevel();
            if (skill.isNotCooltimeReset()) {
                resetBlocked++;
            }
            for (int level = 1; level <= skill.getMaxLevel(); level++) {
                var effect = skill.getEffect(level);
                assertNotNull(effect, "missing effect " + id + " / " + level);
                assertEquals(id, effect.getSourceId());
                assertEquals(level, effect.getLevel());
            }
            if (id != 400011162) { // invisible form with no name in the 282 source
                String name = SkillFactory.getSkillName(id);
                assertTrue(name != null && !name.isBlank() && !name.equals(Integer.toString(id)), "name " + id);
            }
        }
        assertEquals(16308, levels, "282 max levels");
        assertEquals(471, resetBlocked, "282 notCooltimeReset");
        // Catch a fallback to the earlier 25-level templates, and formula or millisecond regressions.
        assertEquals(470, SkillFactory.getSkill(400011001).getEffect(30).getDamage());
        assertEquals(12, SkillFactory.getSkill(400011001).getEffect(30).getAttackCount());
        assertEquals(65, SkillFactory.getSkill(400011003).getEffect(30).getY());
        assertEquals(5, SkillFactory.getSkill(400011079).getEffect(30).getCooldown());
        assertEquals(3, SkillFactory.getSkill(400011131).getEffect(30).getCooldown());
        assertEquals(1, SkillFactory.getSkill(400021047).getEffect(30).getCooldown());
        assertEquals(60, SkillFactory.getSkill(400051022).getEffect(30).getCooldown());
        assertEquals(1, SkillFactory.getSkill(400051073).getEffect(30).getBulletConsume());
    }
}
