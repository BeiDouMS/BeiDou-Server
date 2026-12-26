package org.gms.client;

import org.gms.client.inventory.HexaSkill;
import org.gms.constants.HexaMatrixConstants;
import org.gms.model.pojo.SkillEntry;
import org.gms.net.packet.InPacket;
import org.gms.net.server.channel.handlers.AbstractDealDamageHandler;
import org.gms.net.server.channel.handlers.CloseRangeDamageHandler;
import org.gms.net.server.channel.handlers.MagicDamageHandler;
import org.gms.net.server.channel.handlers.RangedAttackHandler;
import org.gms.net.server.channel.handlers.SkillEffectHandler;
import org.gms.net.server.channel.handlers.TouchMonsterDamageHandler;
import org.gms.server.StatEffect;
import org.gms.server.maps.MapleMap;
import org.gms.service.HexaMatrixService;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class HexaSkillUseTest {
    private static final int ACTIVE = 1341502;

    @Test
    void onlyUniqueActiveCoresRequireTheirOwnGrant() {
        assertTrue(HexaSkillUse.isActive(ACTIVE));
        assertTrue(HexaSkillUse.isActive(11141500));
        assertEquals(10000000, HexaMatrixConstants.activeCoreId(1141500));
        assertEquals(ACTIVE, HexaMatrixConstants.getPrimaryConnectSkill(HexaMatrixConstants.activeCoreId(ACTIVE)));
        assertFalse(HexaSkillUse.isActive(400040006));
        assertFalse(HexaSkillUse.isActive(400011027));
        assertFalse(HexaSkillUse.isActive(1121008));
        for (int core : new int[]{20000000, 30000000, 40000000}) {
            for (int id : HexaMatrixConstants.getConnectSkills(core)) assertFalse(HexaSkillUse.isActive(id));
        }
    }

    @Test
    void missingGrantStopsAllFourAttackPathsBeforeCombat() {
        Client client = mock(Client.class);
        Character hero = mock(Character.class);
        when(hero.getJob()).thenReturn(Job.DARKKNIGHT);
        when(hero.getEnergyBar()).thenReturn(15000);
        when(client.getPlayer()).thenReturn(hero);
        Skill skill = new Skill(ACTIVE);
        StatEffect effect = mock(StatEffect.class);
        skill.addLevelEffect(effect);
        try (var factory = mockStatic(SkillFactory.class)) {
            factory.when(() -> SkillFactory.getSkill(ACTIVE)).thenReturn(skill);
            for (var handler : new AbstractDealDamageHandler[]{new CloseRangeDamageHandler(),
                    new MagicDamageHandler(), new RangedAttackHandler(), new TouchMonsterDamageHandler()}) {
                InPacket packet = mock(InPacket.class);
                when(packet.readInt()).thenReturn(ACTIVE);
                handler.handlePacket(packet, client);
            }
        }
        verify(hero, times(4)).sendPacket(any());
        verify(hero, never()).getMap();
        verifyNoInteractions(effect);
    }

    @Test
    void shortTemplatesAndTemporaryLevelsAreRecheckedAtApplication() {
        Character hero = mock(Character.class);
        Skill skill = new Skill(ACTIVE);
        when(hero.getEditableSkills()).thenReturn(Map.of(skill, new SkillEntry((byte) 30, 30, -1)));
        when(hero.getSkillLevel(ACTIVE)).thenReturn(30);
        assertEquals(0, HexaSkillUse.level(hero, skill));
        assertEquals(0, HexaSkillUse.level(hero, null));
        StatEffect first = mock(StatEffect.class);
        StatEffect second = mock(StatEffect.class);
        skill.addLevelEffect(first);
        skill.addLevelEffect(second);
        var attack = new AbstractDealDamageHandler.AttackInfo();
        attack.skill = ACTIVE;
        assertSame(second, attack.getAttackEffect(hero, skill));
        when(hero.getSkillLevel(ACTIVE)).thenReturn(1);
        when(hero.getSkillExpiration(skill)).thenReturn(Long.MAX_VALUE, 1L);
        assertSame(first, attack.getAttackEffect(hero, skill));
        assertNull(attack.getAttackEffect(hero, skill));
        when(hero.getSkillLevel(ACTIVE)).thenReturn(0);
        assertNull(attack.getAttackEffect(hero, skill));
    }

    @Test
    void preparationUsesRealLevelAndNeverPaysForTheAttack() {
        Character hero = mock(Character.class);
        Client client = mock(Client.class);
        MapleMap map = mock(MapleMap.class);
        when(client.getPlayer()).thenReturn(hero);
        when(hero.getMap()).thenReturn(map);
        Skill skill = new Skill(ACTIVE);
        StatEffect first = mock(StatEffect.class);
        StatEffect second = mock(StatEffect.class);
        skill.addLevelEffect(first);
        skill.addLevelEffect(second);
        InPacket packet = mock(InPacket.class);
        when(packet.readInt()).thenReturn(ACTIVE);
        when(packet.readByte()).thenReturn((byte) 2);
        try (var factory = mockStatic(SkillFactory.class)) {
            factory.when(() -> SkillFactory.getSkill(ACTIVE)).thenReturn(skill);
            var handler = new SkillEffectHandler();
            handler.handlePacket(packet, client);
            verifyNoInteractions(map, first, second);
            verify(client).sendPacket(any());
            when(hero.getSkillLevel(ACTIVE)).thenReturn(1);
            when(hero.getEditableSkills()).thenReturn(Map.of(skill, new SkillEntry((byte) 1, 30, -1)));
            handler.handlePacket(packet, client);
            verify(map, times(2)).broadcastMessage(eq(hero), any(), eq(false));
            verifyNoInteractions(first, second);
        }
    }

    @Test
    void matrixOnlySavesWorkAndExplicitZeroSkillsStayRevoked() {
        Skill skill = new Skill(ACTIVE);
        skill.addLevelEffect(mock(StatEffect.class));
        skill.addLevelEffect(mock(StatEffect.class));
        try (var factory = mockStatic(SkillFactory.class);
             var matrix = mockStatic(HexaMatrixService.class)) {
            factory.when(() -> SkillFactory.getSkill(ACTIVE)).thenReturn(skill);
            Character hero = Character.getDefault(mock(Client.class));
            matrix.when(() -> HexaMatrixService.getSkills(hero.getId()))
                    .thenReturn(List.of(new HexaSkill(ACTIVE, 2)));
            assertEquals(2, HexaSkillUse.level(hero, skill));
            hero.getEditableSkills().put(skill, new SkillEntry((byte) 1, 30, -1));
            assertEquals(1, HexaSkillUse.level(hero, skill));
            hero.getEditableSkills().put(skill, new SkillEntry((byte) 0, 30, -1));
            assertEquals(0, HexaSkillUse.level(hero, skill));
        }
    }
}
