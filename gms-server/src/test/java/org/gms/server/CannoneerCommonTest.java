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
class CannoneerCommonTest {
    private static Data common(Map<String, String> fields) {
        Data data = mock(Data.class);
        fields.forEach((name, expression) -> {
            Data child = mock(Data.class);
            when(child.getType()).thenReturn(DataType.STRING);
            when(child.getData()).thenReturn(expression);
            when(data.getChildByPath(name)).thenReturn(child);
        });
        return data;
    }

    @Test
    void formulaDamageAndTargetCountsAreIndependentOfProjectileCount() {
        Data fields = common(Map.of("attackCount", "2+x", "mobCount", "3+x", "damage", "100+10*x",
                "mpCon", "4+x", "cooltimeMS", "2500", "bulletCount", "1"));
        for (int id : new int[]{5011000, 5301000, 5311013, 5321000, 400051008, 5341500, 5341502}) {
            var effect = StatEffect.loadVSkillEffectFromCommon(fields, id, 2, false);
            assertEquals(4, effect.getAttackCount());
            assertEquals(5, effect.getMobCount());
            assertEquals(120, effect.getDamage());
            assertEquals(6, effect.getMpCon());
            assertEquals(3, effect.getCooldown());
            assertEquals(1, effect.getBulletCount());
            assertEquals(0, effect.getBulletConsume());
        }
    }

    @Test
    void barrageUsesProjectileCountOnlyWhenLinesAreNotSpecified() {
        Data fields = common(Map.of("bulletCount", "4"));
        assertEquals(4, StatEffect.loadVSkillEffectFromCommon(fields, 5321012, 1, false).getAttackCount());
        assertEquals(1, StatEffect.loadVSkillEffectFromCommon(fields, 5321000, 1, false).getAttackCount());
        fields = common(Map.of("bulletCount", "4", "attackCount", "5"));
        assertEquals(5, StatEffect.loadVSkillEffectFromCommon(fields, 5321012, 1, false).getAttackCount());
    }

    @Test
    void monkeyBuffUsesFlatValuesAndRegistersAllFourTimedAttributes() {
        Data fields = common(Map.of("time", "9*x", "indieMhp", "20*x", "indieMmp", "20*x",
                "indieAllStat", "3*u(x/2)", "indieSpeed", "u(x/2)", "indieJump", "u(x/4)",
                "indieAcc", "8*x", "indieEva", "8*x"));
        for (int id : new int[]{5301003, 5320008}) {
            var effect = StatEffect.loadVSkillEffectFromCommon(fields, id, 3, false);
            assertEquals(27000, effect.getDuration());
            assertEquals(4, effect.getStatups().size());
            assertEquals(6, effect.getPartyStat());
            assertEquals(60, effect.getPartyHp());
            assertEquals(60, effect.getPartyMp());
        }
        var other = StatEffect.loadVSkillEffectFromCommon(fields, 5301000, 3, true);
        assertEquals(0, other.getPartyStat());
        assertTrue(other.getStatups().isEmpty());
        assertTrue(StatEffect.isHerosWill(5321006));
    }

    @Test
    void onlyTimedBuffsPublishTemporaryAttributes() {
        Data fields = common(Map.of("time", "10*x", "pad", "4+x", "speed", "x"));
        var buff = StatEffect.loadVSkillEffectFromCommon(fields, 5301000, 2, true);
        assertEquals(20000, buff.getDuration());
        assertEquals(2, buff.getStatups().size());
        assertTrue(StatEffect.loadVSkillEffectFromCommon(fields, 5301000, 2, false).getStatups().isEmpty());
        assertTrue(StatEffect.loadVSkillEffectFromCommon(fields, 91000001, 2, true).getStatups().isEmpty());
    }
}
