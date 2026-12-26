package org.gms.client;

import org.gms.server.StatEffect;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class CannoneerBlessingTest {
    private static StatEffect effect(int id, int amount, boolean skill) {
        StatEffect e = mock(StatEffect.class);
        when(e.isSkill()).thenReturn(skill);
        when(e.getSourceId()).thenReturn(id);
        when(e.getPartyStat()).thenReturn(amount);
        return e;
    }

    @Test
    void statusSlotsDoNotStackOrUseAnUnrelatedOrExpiredEffect() {
        var base = effect(5301003, 30, true);
        var stronger = effect(5320008, 31, true);
        var other = effect(5320007, 100, true);
        var item = effect(5301003, 100, false);
        assertNull(CannoneerTraining.strongerBlessing(null, null));
        assertNull(CannoneerTraining.strongerBlessing(null, other));
        assertNull(CannoneerTraining.strongerBlessing(null, item));
        assertSame(base, CannoneerTraining.strongerBlessing(null, base));
        assertSame(base, CannoneerTraining.strongerBlessing(base, base));
        assertSame(stronger, CannoneerTraining.strongerBlessing(base, stronger));
        assertSame(stronger, CannoneerTraining.strongerBlessing(stronger, base));
        var rank19 = effect(5301003, 30, true);
        when(rank19.getPartyHp()).thenReturn(380);
        when(base.getPartyHp()).thenReturn(400);
        assertSame(base, CannoneerTraining.strongerBlessing(rank19, base));
        assertSame(base, CannoneerTraining.strongerBlessing(base, rank19));
    }
}
