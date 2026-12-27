package org.gms.client;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DeadlyBossHitTest {
    private AbstractCharacterObject create(int hp, int mp) {
        var actor = mock(AbstractCharacterObject.class, withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
        actor.setListener(mock(AbstractCharacterListener.class));
        actor.localMaxHp = Math.max(1, hp);
        actor.hp = hp;
        actor.mp = actor.localMaxMp = mp;
        return actor;
    }

    @Test void confirmedHitUsesActualPoolsAndCannotKillTwice() {
        var actor = create(30000, 29000);
        assertEquals(29999, actor.applyDeadlyBossHit(420));
        assertEquals(1, actor.getHp());
        assertEquals(1, actor.getMp());
        assertEquals(0, actor.applyDeadlyBossHit(Integer.MAX_VALUE));
        assertEquals(1, actor.getHp());
    }

    @Test void cannotHealOrResurrect() {
        var dead = create(0, 123);
        assertEquals(0, dead.applyDeadlyBossHit(100));
        assertEquals(0, dead.getHp());
        assertEquals(123, dead.getMp());
        var dry = create(15, 0);
        assertEquals(14, dry.applyDeadlyBossHit(1));
        assertEquals(0, dry.getMp());
        var low = create(1, 999);
        assertEquals(0, low.applyDeadlyBossHit(2));
        assertEquals(1, low.getMp());
    }

    @Test void missedAndBlockedHitsLeaveBothPoolsUntouched() {
        var actor = create(7, 19);
        assertEquals(0, actor.applyDeadlyBossHit(-1));
        assertEquals(0, actor.applyDeadlyBossHit(0));
        assertEquals(7, actor.getHp());
        assertEquals(19, actor.getMp());
    }
}
