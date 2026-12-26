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
class PathfinderCommonTest {
    @Test
    void cardinalDelugeKeepsAllFourLinesAndDoesNotConsumeItemArrows() {
        Data common = mock(Data.class);
        Map.of("damage", "50+2*x", "mpCon", "5+d(x/4)", "attackCount", "4", "bulletCount", "4",
                "mobCount", "4").forEach((key, expression) -> {
            Data field = mock(Data.class);
            when(field.getType()).thenReturn(DataType.STRING);
            when(field.getData()).thenReturn(expression);
            when(common.getChildByPath(key)).thenReturn(field);
        });
        for (int level = 1; level <= 20; level++) {
            var cast = StatEffect.loadVSkillEffectFromCommon(common, 3011004, level, false);
            assertEquals(50 + 2 * level, cast.getDamage());
            assertEquals(5 + level / 4, cast.getMpCon());
            assertEquals(4, cast.getAttackCount());
            assertEquals(4, cast.getMobCount());
            assertEquals(4, cast.getBulletCount());
            assertEquals(0, cast.getBulletConsume());
        }
    }
}
