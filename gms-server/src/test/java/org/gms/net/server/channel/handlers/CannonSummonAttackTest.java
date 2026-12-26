package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.server.maps.Summon;
import org.gms.server.maps.SummonMovementType;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.awt.Point;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class CannonSummonAttackTest {
    @Test
    void rectanglesAreRelativeToSummonAndMirrorOnlyHorizontally() {
        assertNull(CannonSummonAttack.rule(5211001));
        var at = new Point(10, -10);
        var anchor = CannonSummonAttack.rule(5321003);
        assertTrue(anchor.inside(at, new Point(360, -10), (byte) 0));
        assertFalse(anchor.inside(at, new Point(361, -10), (byte) 1));
        var twins = CannonSummonAttack.rule(5321004);
        assertTrue(twins.inside(at, new Point(-210, -110), (byte) 0));
        assertFalse(twins.inside(at, new Point(-210, -110), (byte) 1));
        var mortar = CannonSummonAttack.rule(5321052);
        assertTrue(mortar.inside(at, new Point(660, 10), (byte) 1));
        assertFalse(mortar.inside(at, new Point(59, -10), (byte) 1));
        assertFalse(mortar.inside(at, new Point(60, 11), (byte) 1));
        assertTrue(CannonSummonAttack.rule(400051038).inside(at, new Point(-540, -360), (byte) 0));
    }

    @Test
    void timersArePerSummonAndEarlyArrivalDoesNotMoveTheNextDeadlineForward() {
        try (var templates = mockStatic(SkillFactory.class)) {
            var owner = mock(Character.class);
            for (int id : new int[]{5321003, 5321004, 5321052, 400051038}) {
                var skill = mock(Skill.class);
                when(skill.getMaxLevel()).thenReturn(1);
                templates.when(() -> SkillFactory.getSkill(id)).thenReturn(skill);
                when(owner.getSkillLevel(skill)).thenReturn((byte) 2);
                var summon = new Summon(owner, id, new Point(), SummonMovementType.FOLLOW);
                assertEquals(1, summon.getSkillLevel());
                assertEquals(id == 5321003 || id == 5321052, summon.isStationary());
                int interval = CannonSummonAttack.rule(id).interval();
                assertTrue(summon.beginCannonAttack(0, interval));
                assertFalse(summon.beginCannonAttack(0, interval));
                assertTrue(summon.beginCannonAttack(interval - 25, interval));
                assertFalse(summon.beginCannonAttack(2L * interval - 45, interval));
                assertTrue(summon.beginCannonAttack(2L * interval, interval));
            }
        }
    }
}
