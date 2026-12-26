package org.gms.constants.game;

import org.gms.constants.game.GameConstants.JobProgression;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 只加载职业规则，不初始化地图、数据库或 Spring 上下文。 */
class JobProgressionTest {
    @Test
    void dualBladeUsesFourBranchesForFiveJobs() {
        int[] branches = {1, 2, 2, 3, 4};
        for (int i = 0; i < branches.length; i++) {
            checkJob(430 + i, branches[i], 0);
        }
    }

    @Test
    void evanKeepsTenBooksIndependentOfTheFourBranches() {
        checkJob(2001, 0, 0);
        checkJob(2200, 1, 0);
        int[] branches = {2, 2, 2, 3, 3, 3, 4, 4, 4};
        for (int i = 0; i < branches.length; i++) {
            checkJob(2210 + i, branches[i], i + 1);
        }
    }

    @Test
    void standardBranchesAreUnchanged() {
        for (int[] line : new int[][] {
                {0, 501, 530, 531, 532}, {0, 500, 520, 521, 522},
                {0, 400, 410, 411, 412}, {0, 400, 420, 421, 422},
                {1000, 1400, 1410, 1411, 1412}, {2000, 2100, 2110, 2111, 2112}
        }) {
            for (int i = 0; i < line.length; i++) {
                checkJob(line[i], i, 0);
            }
        }
    }

    private static void checkJob(int job, int expectedBranch, int expectedBook) {
        int branch = JobProgression.branch(job);
        String label = "job " + job;
        assertEquals(expectedBranch, branch, label);
        assertEquals(expectedBook, JobProgression.skillBook(job), label);
        // 两张表由角色转职及升级的 SP 校验共用，必须按阶段索引。
        assertEquals(new int[]{1, 20, 60, 110, 190}[expectedBranch], JobProgression.levelRange(branch), label);
        assertEquals(new int[]{0, 1, 2, 3, 6}[expectedBranch], JobProgression.spUpgrade(branch), label);
    }
}
