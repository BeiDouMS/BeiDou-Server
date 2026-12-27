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
    @Test
    void speedDualShotUsesThreeProjectileLinesWithoutSpendingArrows() {
        Data common = mock(Data.class);
        Map.of("damage", "105+x", "mpCon", "8+2*d(x/6)", "bulletCount", "3",
                "mobCount", "3").forEach((key, expression) -> {
            Data field = mock(Data.class);
            when(field.getType()).thenReturn(DataType.STRING);
            when(field.getData()).thenReturn(expression);
            when(common.getChildByPath(key)).thenReturn(field);
        });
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
