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
    void cannonHyperSkillsBoundTargetsLinesAndPerLineDamageWithoutChangingTheSharedEffect() {
        var player = mock(org.gms.client.Character.class);
        when(player.getJob()).thenReturn(org.gms.client.Job.CANNONEER4);
        Data fields = common(Map.of("attackCount", "4", "mobCount", "8"));
        var cannon = StatEffect.loadVSkillEffectFromCommon(fields, 5321000, 30, false);
        var monkey = StatEffect.loadVSkillEffectFromCommon(fields, 5321004, 15, false);
        var barrage = StatEffect.loadVSkillEffectFromCommon(fields, 5321012, 30, false);
        assertEquals(4, cannon.getAttackCount(player));
        assertEquals(8, cannon.getMobCount(player));
        for (int id : new int[]{5320043, 5320045, 5320046, 5320047, 5320048, 5320051, 5321054}) {
            when(player.getSkillLevel(id)).thenReturn(1);
        }
        assertEquals(15, cannon.getAttackCount(player));
        assertEquals(10, cannon.getMobCount(player));
        assertEquals(5, monkey.getAttackCount(player));
        assertEquals(15, barrage.getAttackCount(player));
        assertEquals(66, org.gms.client.CannoneerSkillUse.damageRate(player, 5321000, 100), 1e-9);
        assertEquals(120, org.gms.client.CannoneerSkillUse.damageRate(player, 5321004, 100), 1e-9);
        assertEquals(4, cannon.getAttackCount());
        assertEquals(8, cannon.getMobCount());
    }

    @Test
    void emergencyRetreatAndMiniCannonUseTheTemplateDurationAndStock() {
        var fields = common(Map.of("time", "2+d(x/5)", "prop", "25+3*x", "z", "-15-3*x"));
        var effect = StatEffect.loadVSkillEffectFromCommon(fields, 5011002, 10, false);
        assertEquals(-45, effect.getMonsterStati().get(org.gms.client.status.MonsterStatus.SPEED));
        assertEquals(4000, effect.getDuration());
        var mini = new CannonAmmunition(5, 4_000);
        for (int i = 0; i < 5; i++) assertTrue(mini.consume(101, 500L * i));
        assertEquals(1500, mini.waitMillis(101, 2500));
        assertFalse(mini.consume(101, 3999));
        assertTrue(mini.consume(101, 4000));
        assertEquals(4000, mini.waitMillis(101, 4000));
    }

    @Test
    void supportRequiresAValidSessionAndDoesNotLeakAcrossMapChanges() {
        var player = mock(org.gms.client.Character.class);
        when(player.isAlive()).thenReturn(true);
        when(player.isLoggedInWorld()).thenReturn(true);
        when(player.getJob()).thenReturn(org.gms.client.Job.CANNONEER4);
        var armor = StatEffect.loadVSkillEffectFromCommon(common(Map.of("time", "2500")), 5311016, 1, true);
        var will = StatEffect.loadVSkillEffectFromCommon(common(Map.of()), 5321006, 1, true);
        assertEquals(2500, armor.getDuration());
        VSkillAuras.cannonSupport(player, armor);
        assertEquals(0, VSkillCast.incoming(player, 10));
        assertFalse(VSkillAuras.protectedByWill(player));
        VSkillAuras.cannonSupport(player, will);
        assertTrue(VSkillAuras.protectedByWill(player));
        VSkillAuras.leave(player);
        assertFalse(VSkillAuras.protectedByWill(player));
        assertEquals(10, VSkillCast.incoming(player, 10));
    }

    @Test
    void explosiveDamageUsesTheFieldsNamedByTheSkillDescriptions() {
        var fields = common(Map.of("q", "800+32*x", "q2", "5", "u", "15"));
        var missile = StatEffect.loadVSkillEffectFromCommon(fields, 400051024, 30, false);
        assertEquals(1760, missile.getDamage());
        assertEquals(5, missile.getAttackCount());
        assertEquals(15, missile.getMobCount());
        fields = common(Map.of("u", "700+28*x", "v", "3", "z", "8"));
        var shells = StatEffect.loadVSkillEffectFromCommon(fields, 400051074, 30, true);
        assertEquals(1540, shells.getDamage());
        assertEquals(3, shells.getAttackCount());
        assertEquals(8, shells.getMobCount());
        assertEquals(0, StatEffect.loadVSkillEffectFromCommon(fields, 400051024, 30, false).getDamage());
    }

    @Test
    void summonSlotsDistinguishStationaryAndFollowingAttackers() {
        var fields = common(Map.of("time", "12", "damage", "800", "attackCount", "3"));
        for (int id : new int[]{5321003, 5321004, 5321052, 400051038}) {
            var effect = StatEffect.loadVSkillEffectFromCommon(fields, id, 1, false);
            assertEquals(12000, effect.getDuration());
            assertEquals(1, effect.getStatups().size());
            assertEquals(id == 5321003 || id == 5321052
                    ? org.gms.client.BuffStat.PUPPET : org.gms.client.BuffStat.SUMMON, effect.getStatups().getFirst().getLeft());
        }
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
