package org.gms.client;

import org.gms.client.status.MonsterStatus;
import org.gms.client.status.MonsterStatusEffect;
import org.gms.server.life.Monster;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class CannoneerSlumberTest {
    private final CannoneerSlumber slumber = new CannoneerSlumber();
    private final Skill skill = new Skill(CannoneerSlumber.SKILL);

    @Test
    void noticesResolveBothStatesForTheRecipientAndUseServerDefaultForUnsetLanguage() {
        assertEquals("沉睡已开启，命中时有机会使怪物减速。", CannoneerSlumber.notice(3, true));
        assertEquals("Slumber is on. Hits have a chance to slow monsters.", CannoneerSlumber.notice(2, true));
        assertEquals("沉睡已关闭。", CannoneerSlumber.notice(3, false));
        assertEquals("Slumber is off.", CannoneerSlumber.notice(2, false));
        // OfflineGameContext 的服务器默认语言是 zh-CN，Client 未设置时语言字段为 0。
        assertEquals(CannoneerSlumber.notice(3, true), CannoneerSlumber.notice(0, true));
    }

    @Test
    void togglingAndClearingArePerCharacter() {
        Monster target = mock(Monster.class);
        assertFalse(slumber.apply(null, target, skill, 10, 0));
        assertTrue(slumber.toggle());
        assertFalse(new CannoneerSlumber().apply(null, target, skill, 10, 0));
        assertFalse(slumber.toggle());
        assertFalse(slumber.apply(null, target, skill, 10, 0));
        assertTrue(slumber.toggle());
        slumber.clear();
        assertFalse(slumber.apply(null, target, skill, 10, 0));
        verifyNoInteractions(target);
    }

    @Test
    void validRanksRollOncePerMonsterAndScaleSlowForFiveSeconds() {
        Character owner = mock(Character.class);
        Monster target = mock(Monster.class);
        slumber.toggle();
        for (int rank : new int[]{0, 16}) assertFalse(slumber.apply(owner, target, skill, rank, 0));
        assertFalse(slumber.apply(owner, target, skill, 1, 41));
        assertFalse(slumber.apply(owner, target, skill, 15, 55));
        verifyNoInteractions(target);
        when(target.applyStatus(eq(owner), any(), eq(false), eq(5000L))).thenReturn(true);
        assertTrue(slumber.apply(owner, target, skill, 1, 40));
        assertTrue(slumber.apply(owner, target, skill, 15, 54));
        var effects = ArgumentCaptor.forClass(MonsterStatusEffect.class);
        verify(target, times(2)).applyStatus(eq(owner), effects.capture(), eq(false), eq(5000L));
        assertEquals(Map.of(MonsterStatus.SPEED, -6), effects.getAllValues().getFirst().getStati());
        assertEquals(Map.of(MonsterStatus.SPEED, -90), effects.getValue().getStati());
        assertTrue(CannoneerSlumber.permitsBossSlow(effects.getValue()));
        effects.getValue().removeActiveStatus(MonsterStatus.SPEED);
        assertTrue(effects.getValue().getStati().isEmpty());
    }

    @Test
    void bossExceptionCannotCarryOtherStatusesOrSkills() {
        assertFalse(CannoneerSlumber.permitsBossSlow(null));
        assertFalse(CannoneerSlumber.permitsBossSlow(new MonsterStatusEffect(
                Map.of(MonsterStatus.SPEED, -10), null, null, true)));
        assertFalse(CannoneerSlumber.permitsBossSlow(new MonsterStatusEffect(
                Map.of(MonsterStatus.SPEED, -10, MonsterStatus.STUN, 1), skill, null, false)));
        assertFalse(CannoneerSlumber.permitsBossSlow(new MonsterStatusEffect(
                Map.of(MonsterStatus.SPEED, -10), new Skill(5311010), null, false)));
        assertFalse(CannoneerSlumber.permitsBossSlow(new MonsterStatusEffect(
                Map.of(MonsterStatus.SPEED, 20), skill, null, false)));
    }
}
