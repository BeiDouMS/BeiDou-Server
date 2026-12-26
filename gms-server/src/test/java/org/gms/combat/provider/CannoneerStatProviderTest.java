package org.gms.combat.provider;

import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.combat.stat.CombatStatProfile;
import org.gms.combat.stat.CombatStatResolver;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class CannoneerStatProviderTest {
    private static CombatStatProfile profile(int job, boolean cannon, int rank) {
        return new CombatStatResolver().resolve(CannoneerStatProvider.passives(job, cannon, id -> rank));
    }

    @Test
    void unlearnedAndOtherJobSkillsNeverContributeConstants() {
        for (int job : new int[] {0, 500, 501, 511, 522, 533, 1512}) {
            assertTrue(profile(job, true, 10).isEmpty());
        }
        assertTrue(profile(532, true, 0).isEmpty());
        assertTrue(profile(532, true, -1).isEmpty());
        var player = mock(Character.class);
        when(player.getJob()).thenReturn(Job.CANNONEER2);
        when(player.getSkillLevel(5300004)).thenReturn(1);
        var second = new CombatStatResolver().resolve(new CannoneerStatProvider().provide(player));
        assertEquals(8, second.critRate);
        assertEquals(1, second.critDam);
        assertEquals(1.0, second.finalDamageMultiplier);
        assertEquals(0, second.bossDamR);
    }

    @Test
    void thirdJobCapsSkillsAndDoesNotReceiveFourthJobBonuses() {
        var third = profile(531, true, 100);
        assertEquals(40, third.critRate);
        assertEquals(20, third.critDam);
        assertEquals(40, third.damR);
        assertEquals(20, third.asrR);
        assertEquals(List.of(10, 5, 5), third.finalDamageSources);
        assertEquals(0, third.ignorePDR);
        assertEquals(0, third.bossDamR);
    }

    @Test
    void weaponConditionsAndSeparateFinalDamageSourcesArePreserved() {
        var fourth = profile(532, true, 30);
        assertEquals(29, fourth.bossDamR);
        assertEquals(20, fourth.ignorePDR);
        assertEquals(1.10 * 1.05 * 1.05 * 1.32, fourth.finalDamageMultiplier, 1e-9);
        var unarmed = profile(532, false, 30);
        assertEquals(0, unarmed.ignorePDR);
        assertEquals(1.10 * 1.05 * 1.32, unarmed.finalDamageMultiplier, 1e-9);
        assertEquals(29, unarmed.bossDamR);
    }

    @Test
    void onlyGlobalPassivesContributeAndOddRanksRoundAsAuthored() {
        var profile = profile(532, true, 3);
        assertEquals(16, profile.bossDamR);
        assertEquals(6, profile.ignorePDR);
        assertEquals(34, profile.critRate);
        assertEquals(6, profile.critDam);
        assertEquals(26, profile.damR);
        assertEquals(8, profile.asrR);
        assertTrue(CannoneerStatProvider.passives(532, true, id ->
                id == 5321012 || id == 5320050 || id == 5321054 ? 1 : 0).isEmpty());
    }
}
