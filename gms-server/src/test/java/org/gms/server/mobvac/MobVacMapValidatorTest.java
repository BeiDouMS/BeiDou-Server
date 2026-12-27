package org.gms.server.mobvac;

import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class MobVacMapValidatorTest {

    private static final int NORMAL_WILD_MAP = 104040000; // 射手村训练场 I（白名单常规野外图）
    private static final int WILD_BOSS_MAP = 100000005;   // 蘑菇王野外 Boss 图

    @Test
    void allowsNormalWildMapWithoutBossOrElite() {
        MobVacMapValidator.MapCheckResult res = MobVacMapValidator.validateMapFlags(
                NORMAL_WILD_MAP, true, false, false, false,
                0, 0, -1, true, false,
                true, false, false, Collections.emptySet());
        assertTrue(res.allowed());
        assertEquals(MobVacMapValidator.RejectCode.OK, res.code());
    }

    @Test
    void blocksTownEventDungeonAndExtraForbiddenMaps() {
        assertEquals(MobVacMapValidator.RejectCode.NOT_WILD_FIELD,
                MobVacMapValidator.validateMapFlags(NORMAL_WILD_MAP, true, true, false, false,
                        0, 0, -1, true, false, true, false, false, Set.of()).code());
        assertEquals(MobVacMapValidator.RejectCode.NOT_WILD_FIELD,
                MobVacMapValidator.validateMapFlags(NORMAL_WILD_MAP, true, false, true, false,
                        0, 0, -1, true, false, true, false, false, Set.of()).code());
        assertEquals(MobVacMapValidator.RejectCode.NOT_WILD_FIELD,
                MobVacMapValidator.validateMapFlags(NORMAL_WILD_MAP, true, false, false, true,
                        0, 0, -1, true, false, true, false, false, Set.of()).code());
        assertEquals(MobVacMapValidator.RejectCode.NOT_WILD_FIELD,
                MobVacMapValidator.validateMapFlags(NORMAL_WILD_MAP, true, false, false, false,
                        0, 0, -1, true, true, true, false, false, Set.of()).code());
        assertEquals(MobVacMapValidator.RejectCode.FORBIDDEN_MAP,
                MobVacMapValidator.validateMapFlags(NORMAL_WILD_MAP, true, false, false, false,
                        0, 0, -1, true, false, true, false, false, Set.of(NORMAL_WILD_MAP)).code());
    }

    @Test
    void blocksAllThreeLayersOfBossAndElite() {
        // 层 1：WildBossDefinitions 托管野外 Boss 图
        assertTrue(MobVacMapValidator.isWildBossMap(WILD_BOSS_MAP));
        assertEquals(MobVacMapValidator.RejectCode.HAS_BOSS_OR_ELITE,
                MobVacMapValidator.validateMapFlags(WILD_BOSS_MAP, true, false, false, false,
                        0, 0, -1, true, false, true, false, false, Set.of()).code());

        // 层 2：地图原生刷怪点含 Boss
        assertEquals(MobVacMapValidator.RejectCode.HAS_BOSS_OR_ELITE,
                MobVacMapValidator.validateMapFlags(NORMAL_WILD_MAP, true, false, false, false,
                        0, 0, -1, true, false, true, true, false, Set.of()).code());

        // 层 3：场上存在存活精英怪或 Boss
        assertEquals(MobVacMapValidator.RejectCode.HAS_BOSS_OR_ELITE,
                MobVacMapValidator.validateMapFlags(NORMAL_WILD_MAP, true, false, false, false,
                        0, 0, -1, true, false, true, false, true, Set.of()).code());
    }

    @Test
    void blocksMapWithoutNormalSpawnPoints() {
        assertEquals(MobVacMapValidator.RejectCode.NO_SPAWN_POINTS,
                MobVacMapValidator.validateMapFlags(NORMAL_WILD_MAP, true, false, false, false,
                        0, 0, -1, true, false, false, false, false, Set.of()).code());
    }
}
