package org.gms.server;

import org.gms.provider.Data;
import org.gms.provider.wz.DataType;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class MercedesCommonTest {
    private static Data common(Map<String, String> fields) {
        Data common = mock(Data.class);
        fields.forEach((key, expression) -> {
            Data field = mock(Data.class);
            when(field.getType()).thenReturn(DataType.STRING);
            when(field.getData()).thenReturn(expression);
            when(common.getChildByPath(key)).thenReturn(field);
        });
        return common;
    }

    @Test
    void jumpOnlyConsumesMpAndGetsBothMotionValuesAtEveryRank() {
        var common = common(Map.of("mpCon", "30-2*x", "x", "350+30*x", "y", "285+20*x"));
        for (int level = 1; level <= 10; level++) {
            var cast = StatEffect.loadVSkillEffectFromCommon(common, 23001002, level, false);
            assertEquals(30 - 2 * level, cast.getMpCon());
            assertEquals(350 + 30 * level, cast.getX());
            assertEquals(285 + 20 * level, cast.getY());
        }
    }

    @Test
    void piercingUsesFourProjectileLinesAndUpToSixTargetsWithoutSpendingArrows() {
        var common = common(Map.of("damage", "80+2*x", "mpCon", "14+d(x/2)", "bulletCount", "4",
                "mobCount", "6"));
        for (int level = 1; level <= 20; level++) {
            var cast = StatEffect.loadVSkillEffectFromCommon(common, 23101000, level, false);
            assertEquals(80 + 2 * level, cast.getDamage());
            assertEquals(14 + level / 2, cast.getMpCon());
            assertEquals(4, cast.getAttackCount());
            assertEquals(6, cast.getMobCount());
            assertEquals(4, cast.getBulletCount());
            assertEquals(0, cast.getBulletConsume());
        }
    }

    @Test
    void speedDualShotUsesThreeProjectileLinesWithoutSpendingArrows() {
        var common = common(Map.of("damage", "105+x", "mpCon", "8+2*d(x/6)", "bulletCount", "3",
                "mobCount", "3"));
        for (int level = 1; level <= 20; level++) {
            var cast = StatEffect.loadVSkillEffectFromCommon(common, 23001000, level, false);
            assertEquals(105 + level, cast.getDamage());
            assertEquals(8 + 2 * (level / 6), cast.getMpCon());
            assertEquals(3, cast.getAttackCount());
            assertEquals(3, cast.getMobCount());
            assertEquals(3, cast.getBulletCount());
            assertEquals(0, cast.getBulletConsume());
        }
    }
}
