package org.gms.server;

import org.gms.client.SkillFactory;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Isolated JVM integration test. Loads the real selected WZ directory without a running channel. */
class ArtisanSkillLoadIT {
    @Test void templates() {
        SkillFactory.loadAllSkills();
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
}
