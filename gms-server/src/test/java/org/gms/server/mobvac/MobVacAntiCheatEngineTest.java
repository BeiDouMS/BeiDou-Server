package org.gms.server.mobvac;

import org.junit.jupiter.api.Test;

import java.awt.Point;

import static org.junit.jupiter.api.Assertions.*;

class MobVacAntiCheatEngineTest {

    @Test
    void detectsIllegalTeleportAndUpwardJump() {
        MobVacGlobalConfig cfg = MobVacGlobalConfig.defaults();

        // 正常陆地移动
        MobVacAntiCheatEngine.StepEval ok = MobVacAntiCheatEngine.evaluateMoveStep(
                new Point(100, 200), new Point(220, 200), false, cfg);
        assertFalse(ok.illegal());
        assertEquals(0, ok.scoreDelta());

        // 中等超限瞬移（>450px）→ 1 分
        MobVacAntiCheatEngine.StepEval mid = MobVacAntiCheatEngine.evaluateMoveStep(
                new Point(100, 200), new Point(620, 200), false, cfg);
        assertTrue(mid.illegal());
        assertEquals(1, mid.scoreDelta());

        // 极端全图瞬移（>810px）→ 2 分
        MobVacAntiCheatEngine.StepEval extreme = MobVacAntiCheatEngine.evaluateMoveStep(
                new Point(0, 200), new Point(950, 200), false, cfg);
        assertTrue(extreme.illegal());
        assertEquals(2, extreme.scoreDelta());

        // 非飞行怪向上跨平台吸怪（dy = 260 > 220）→ 命中
        MobVacAntiCheatEngine.StepEval up = MobVacAntiCheatEngine.evaluateMoveStep(
                new Point(100, 300), new Point(120, 40), false, cfg);
        assertTrue(up.illegal());

        // 飞行怪向上 260px（总距 <= 450px）→ 放行防误封
        MobVacAntiCheatEngine.StepEval flyUp = MobVacAntiCheatEngine.evaluateMoveStep(
                new Point(100, 300), new Point(120, 40), true, cfg);
        assertFalse(flyUp.illegal());
    }

    @Test
    void detectsFakeVacRangedAttackWithSkillExemptions() {
        MobVacGlobalConfig cfg = MobVacGlobalConfig.defaults();

        // 正常近/远程攻击距离
        assertFalse(MobVacAntiCheatEngine.isIllegalAttackDistance(
                new Point(100, 100), new Point(450, 120), 1101005, cfg));

        // 未开吸怪隔空 1100px 打怪 → 拦截
        assertTrue(MobVacAntiCheatEngine.isIllegalAttackDistance(
                new Point(100, 100), new Point(1200, 100), 1101005, cfg));

        // 暴风雪/V 技能全屏大招豁免
        assertFalse(MobVacAntiCheatEngine.isIllegalAttackDistance(
                new Point(100, 100), new Point(1500, 100), 2121007, cfg));
        assertFalse(MobVacAntiCheatEngine.isIllegalAttackDistance(
                new Point(100, 100), new Point(1500, 100), 400011000, cfg));
    }
}
