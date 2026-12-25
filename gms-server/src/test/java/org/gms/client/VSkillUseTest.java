package org.gms.client;

import org.gms.net.packet.InPacket;
import org.gms.net.server.channel.handlers.AbstractDealDamageHandler;
import org.gms.net.server.channel.handlers.CloseRangeDamageHandler;
import org.gms.net.server.channel.handlers.MagicDamageHandler;
import org.gms.net.server.channel.handlers.RangedAttackHandler;
import org.gms.net.server.channel.handlers.SkillEffectHandler;
import org.gms.net.server.channel.handlers.TouchMonsterDamageHandler;
import org.gms.server.StatEffect;
import org.gms.server.maps.MapleMap;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class VSkillUseTest {
    @Test
    void directSkillRequiresAnOwnedLevelAndLoadedEffects() {
        assertEquals(0, VSkillUse.resolve(400011004, 30, 112, k -> 0));
        assertEquals(0, VSkillUse.resolve(400011004, 0, 112, k -> 25));
        assertEquals(30, VSkillUse.resolve(400011004, 30, 112, k -> 35));
        assertFalse(VSkillUse.isFifthJob(500001016));
        assertFalse(VSkillUse.isFifthJob(400060000));
    }

    @Test
    void serverTriggeredSpecialCoresAreNotManualAttacksEvenWithLegacyRecords() {
        int[] effects = {2, 3, 5, 6, 7, 8, 10, 11, 13, 14, 15, 16, 17, 102, 103, 104, 106, 107};
        for (int suffix : effects) {
            assertEquals(0, VSkillUse.resolve(400007000 + suffix, 30, 112, k -> 20));
        }
        assertEquals(20, VSkillUse.resolve(400001007, 30, 112, k -> 20));
    }

    @Test
    void orderedParentsUseTheFirstOwnedLevelAndRespectTheChildCap() {
        Map<Integer, Integer> skills = Map.of(400011017, 18, 400011116, 28);
        assertEquals(18, VSkillUse.resolve(400010028, 30, 3712, k -> skills.getOrDefault(k, 0)));
        assertEquals(15, VSkillUse.resolve(400010028, 15, 3712, k -> k == 400011116 ? 28 : 0));
        assertEquals(3, VSkillUse.resolve(400010028, 30, 3712, k -> skills.getOrDefault(k, 3)));
        assertEquals(0, VSkillUse.resolve(400010028, 30, 3712, k -> 0));
        assertEquals(20, VSkillUse.resolve(400011125, 30, 112, k -> k == 500001016 ? 20 : 0));
    }

    @Test
    void openingAndInstalledSkillsCannotBypassTheJobOrParentWithAStaleChildRecord() {
        assertEquals(0, VSkillUse.resolve(400040006, 30, 434, k -> k == 400040006 ? 30 : 0));
        assertEquals(0, VSkillUse.resolve(400040006, 30, 412, k -> 30));
        assertEquals(8, VSkillUse.resolve(400040006, 30, 434, k -> k == 400041006 ? 8 : 29));
        assertEquals(0, VSkillUse.resolve(400041092, 30, 434, k -> 30));
        assertEquals(11, VSkillUse.resolve(400041092, 30, 3612, k -> k == 400041007 ? 11 : 30));
    }

    @Test
    void grandisBlessingRequiresItsOwnFamilyAndSourceSkill() {
        int[] jobs = {6112, 15112, 16112};
        for (int i = 0; i < jobs.length; i++) {
            int child = 400001047 + i;
            assertEquals(13, VSkillUse.resolve(child, 30, jobs[i], k -> k == 400001046 ? 13 : 0));
            assertEquals(0, VSkillUse.resolve(child, 30, jobs[i], k -> k == child ? 13 : 0));
            assertEquals(0, VSkillUse.resolve(child, 30, jobs[(i + 1) % 3], k -> 13));
        }
    }

    @Test
    void actualAttackResolvesHiddenBladeTempestAtTheEquippedParentLevel() {
        Character hero = mock(Character.class);
        when(hero.getJob()).thenReturn(Job.BLADE_MASTER);
        when(hero.getSkillLevel(400041006)).thenReturn(2, 0);
        Skill opening = new Skill(400040006);
        opening.addLevelEffect(mock(StatEffect.class));
        StatEffect second = mock(StatEffect.class);
        opening.addLevelEffect(second);
        var attack = new AbstractDealDamageHandler.AttackInfo();
        attack.skill = opening.getId();
        assertSame(second, attack.getAttackEffect(hero, opening));
        assertNull(attack.getAttackEffect(hero, opening));
    }

    @Test
    void unlearnedFifthJobAttacksStopBeforeCombatAndRestoreInput() {
        Character hero = mock(Character.class);
        when(hero.getJob()).thenReturn(Job.HERO);
        when(hero.getEnergyBar()).thenReturn(15000);
        Client client = mock(Client.class);
        when(client.getPlayer()).thenReturn(hero);
        Skill skill = new Skill(400011004);
        skill.addLevelEffect(mock(StatEffect.class));
        try (var factory = mockStatic(SkillFactory.class)) {
            factory.when(() -> SkillFactory.getSkill(skill.getId())).thenReturn(skill);
            for (var handler : new AbstractDealDamageHandler[]{new CloseRangeDamageHandler(),
                    new MagicDamageHandler(), new RangedAttackHandler(), new TouchMonsterDamageHandler()}) {
                InPacket packet = mock(InPacket.class);
                when(packet.readInt()).thenReturn(skill.getId());
                handler.handlePacket(packet, client);
            }
        }
        verify(hero, times(4)).sendPacket(any());
        verify(hero, never()).getMap();
    }

    @Test
    void preparationPacketCannotForgeLevelOrTriggerPaymentTwice() {
        Client client = mock(Client.class);
        Character hero = mock(Character.class);
        MapleMap map = mock(MapleMap.class);
        when(client.getPlayer()).thenReturn(hero);
        when(hero.getMap()).thenReturn(map);
        when(hero.getJob()).thenReturn(Job.BLADE_MASTER);
        when(hero.isAlive()).thenReturn(true);
        Skill skill = new Skill(400040006);
        StatEffect effect = mock(StatEffect.class);
        skill.addLevelEffect(effect);
        InPacket packet = mock(InPacket.class);
        when(packet.readInt()).thenReturn(skill.getId());
        when(packet.readByte()).thenReturn((byte) 30);
        try (var factory = mockStatic(SkillFactory.class)) {
            factory.when(() -> SkillFactory.getSkill(skill.getId())).thenReturn(skill);
            var handler = new SkillEffectHandler();
            handler.handlePacket(packet, client);
            verifyNoInteractions(map);
            handler.handlePacket(packet, client);
            verifyNoInteractions(map);
            verifyNoInteractions(effect);
        }
    }
}
