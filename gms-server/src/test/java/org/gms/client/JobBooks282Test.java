package org.gms.client;

import org.gms.constants.HexaMatrixConstants;
import org.gms.service.VCoreCatalog;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class JobBooks282Test {
    @Test
    void ordinaryBooksStopAtTheCurrentStageAndExcludeAllSiblingBranches() {
        var beginners = new HashSet<Integer>();
        var advanced = new HashSet<Integer>();
        assertEquals(28, JobBooks282.routes().size());
        for (var route : JobBooks282.routes()) {
            assertEquals(5, route.size());
            beginners.add(route.getFirst());
            for (int i = 1; i <= 4; i++) assertTrue(advanced.add(route.get(i)));
        }
        assertEquals(24, beginners.size());
        assertEquals(112, advanced.size());
        assertTrue(beginners.stream().noneMatch(advanced::contains));

        for (var route : JobBooks282.routes()) {
            for (int stage = 0; stage <= 4; stage++) {
                int job = route.get(stage);
                var expected = route.subList(0, stage + 1);
                assertEquals(stage, JobBooks282.stageOf(job));
                assertEquals(expected, JobBooks282.booksFor(job));
                for (var other : JobBooks282.routes()) {
                    for (int book : other) {
                        assertEquals(expected.contains(book), JobBooks282.matchesSkillBook(job, book * 10000 + 1000));
                    }
                }
                if (stage < 4) assertEquals(0, VCoreCatalog.grantSkills(job).length);
            }
        }
    }

    @Test
    void sharedBeginnerBooksDoNotSelectOrMergeBranches() {
        assertEquals(List.of(3000), JobBooks282.booksFor(3000));
        assertEquals(List.of(3001), JobBooks282.booksFor(3001));
        assertEquals(List.of(3000, 3200, 3210, 3211, 3212), JobBooks282.booksFor(3212));
        assertEquals(List.of(3000, 3300, 3310, 3311, 3312), JobBooks282.booksFor(3312));
        assertEquals(List.of(3000, 3500, 3510, 3511, 3512), JobBooks282.booksFor(3512));
        assertEquals(List.of(3000, 3700, 3710, 3711, 3712), JobBooks282.booksFor(3712));
        assertEquals(List.of(3001, 3100, 3110, 3111, 3112), JobBooks282.booksFor(3112));
        assertEquals(List.of(3001, 3101, 3120, 3121, 3122), JobBooks282.booksFor(3122));
        assertEquals(List.of(3002, 3600), JobBooks282.booksFor(3600));
        assertEquals(1, JobBooks282.stageOf(3101));
        assertFalse(JobBooks282.matchesSkillBook(3122, 31001000));
        assertFalse(JobBooks282.matchesSkillBook(3112, 31011000));
    }

    @Test
    void existing083JobsAndInvalidIdsDoNotFallThroughToAnApproximateBook() {
        for (int job : new int[]{-1, 0, 301, 332, 434, 501, 532, 1112, 2000, 2001, 2002, 2112, 2217,
                2218, 2300, 2312, 3113, 5114, 11212, 17002, 40001, 65536 + 5112, Integer.MAX_VALUE}) {
            assertEquals(-1, JobBooks282.stageOf(job));
            assertTrue(JobBooks282.booksFor(job).isEmpty());
            assertFalse(JobBooks282.matchesSkillBook(job, 51001000));
        }
        assertEquals(List.of(15002, 15100), JobBooks282.booksFor(15100));
        assertEquals(List.of(16002, 16100), JobBooks282.booksFor(16100));
        assertEquals(List.of(17001, 17200), JobBooks282.booksFor(17200));
        assertEquals(List.of(10000, 10100), JobBooks282.booksFor(10100));
        assertTrue(JobBooks282.matchesSkillBook(17512, 175121000));
        assertFalse(JobBooks282.matchesSkillBook(17512, (65536 + 17512) * 10000 + 1000));
        assertFalse(JobBooks282.matchesSkillBook(17512, -175121000));
        assertFalse(JobBooks282.matchesSkillBook(17512, Integer.MAX_VALUE));
        assertThrows(UnsupportedOperationException.class, () -> JobBooks282.routes().clear());
        assertThrows(UnsupportedOperationException.class, () -> JobBooks282.routes().getFirst().set(0, 0));
        assertThrows(UnsupportedOperationException.class, () -> JobBooks282.booksFor(3122).set(1, 3100));
    }

    // 职业批次282/技能排期.tsv 新增二至九：四转编号、两项六转候选、四项五转主技能。
    private record Matrix(int job, int firstHexa, int secondHexa, int... fifth) {}

    @Test
    void vCoreGroupsMatchTheScheduleButMatrixSkillsAreNeverOrdinaryBooks() {
        var expected = List.of(
                new Matrix(5112, 51141500, 51141503, 400011011, 400011032, 400011083, 400011127),
                new Matrix(2512, 25141500, 25141503, 400051010, 400051022, 400051043, 400051078),
                new Matrix(2412, 24141500, 24141503, 400041009, 400041022, 400041040, 400041055),
                new Matrix(2712, 27141500, 27141502, 400021005, 400021041, 400021071, 400021105),
                new Matrix(3212, 32141500, 32141502, 400021006, 400021047, 400021069, 400021087),
                new Matrix(3312, 33141500, 33141504, 400031071, 400031072, 400031074, 400031076),
                new Matrix(3512, 35141500, 35141504, 400051009, 400051017, 400051041, 400051068),
                new Matrix(3712, 37141500, 37141502, 400011017, 400011028, 400011091, 400011116),
                new Matrix(3112, 31141500, 31141504, 400011006, 400011057, 400011077, 400011110),
                new Matrix(3122, 31241500, 31241503, 400011010, 400011038, 400011090, 400011112),
                new Matrix(3612, 36141500, 36141504, 400041007, 400041029, 400041044, 400041057),
                new Matrix(6112, 61141500, 61141502, 400011012, 400011058, 400011079, 400011118),
                new Matrix(6312, 63141500, 63141506, 400031061, 400031065, 400031062, 400031066),
                new Matrix(6412, 64141500, 64141503, 400041033, 400041035, 400041041, 400041074),
                new Matrix(6512, 65141500, 65141504, 400051011, 400051018, 400051046, 400051072),
                new Matrix(15112, 151141500, 151141502, 400011105, 400011108, 400011109, 400011136),
                new Matrix(15212, 152141500, 152141508, 400021061, 400021063, 400021068, 400021099),
                new Matrix(15412, 154141500, 154141504, 400041082, 400041084, 400041087, 400041089),
                new Matrix(15512, 155141500, 155141502, 400051334, 400051036, 400051047, 400051080),
                new Matrix(14212, 142141500, 142141502, 400021158, 400021159, 400021161, 400021163),
                new Matrix(16212, 162141500, 162141502, 400021122, 400021123, 400021129, 400021130),
                new Matrix(16412, 164141500, 164141503, 400041048, 400041050, 400041052, 400041063),
                new Matrix(16112, 161141500, 161141506, 400011147, 400011150, 400011153, 400011157),
                new Matrix(4112, 41141500, 41141505, 400011026, 400011029, 400011104, 400011138),
                new Matrix(4212, 42141500, 42141501, 400021017, 400021054, 400021078, 400021155),
                new Matrix(17212, 172141500, 172141501, 400021134, 400021137, 400021138, 400021139),
                new Matrix(17512, 175141500, 175141503, 400051084, 400051086, 400051088, 400051089),
                new Matrix(10112, 101141500, 101141503, 400011015, 400011039, 400011098, 400011134)
        );
        Set<Integer> fourth = new HashSet<>();
        for (var route : JobBooks282.routes()) fourth.add(route.getLast());
        Set<Integer> matrixSkills = new HashSet<>();
        for (var group : expected) {
            assertTrue(fourth.remove(group.job()));
            assertArrayEquals(group.fifth(), VCoreCatalog.grantSkills(group.job()));
            for (int skill : group.fifth()) assertTrue(matrixSkills.add(skill));
            for (int skill : new int[]{group.firstHexa(), group.secondHexa()}) {
                int core = HexaMatrixConstants.activeCoreId(skill);
                assertNotEquals(0, core, Integer.toString(skill));
                assertEquals(skill, HexaMatrixConstants.getPrimaryConnectSkill(core));
                assertTrue(matrixSkills.add(skill));
            }
        }
        assertTrue(fourth.isEmpty());
        assertArrayEquals(new int[]{400011163}, VCoreCatalog.linked(10010006));
        assertArrayEquals(new int[]{400021062}, VCoreCatalog.linked(10020022));
        assertArrayEquals(new int[]{400051048}, VCoreCatalog.linked(10050027));
        matrixSkills.addAll(List.of(400011163, 400021062, 400051048));
        assertEquals(112 + 56 + 3, matrixSkills.size());
        for (var route : JobBooks282.routes()) {
            for (int skill : matrixSkills) assertFalse(JobBooks282.matchesSkillBook(route.getLast(), skill));
        }
    }
}
