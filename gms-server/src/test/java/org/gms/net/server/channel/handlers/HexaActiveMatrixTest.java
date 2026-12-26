package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.model.pojo.SkillEntry;
import org.gms.net.packet.InPacket;
import org.gms.server.StatEffect;
import org.gms.service.HexaMatrixService;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.Map;

import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class HexaActiveMatrixTest {
    private static final int SKILL = 1141500;
    private static final int CORE = 10000000;
    private static final int CID = 37742;

    private static void dispatch(Client client, int type, int id) {
        InPacket packet = mock(InPacket.class);
        when(packet.available()).thenReturn(16);
        when(packet.readInt()).thenReturn(type, id, 1, 0);
        new HexaMatrixHandler().handlePacket(packet, client);
    }

    @Test
    void existingCoreAndClientSkillRequestsResolveToTheSameGrantedCore() {
        var client = mock(Client.class);
        var hero = mock(Character.class);
        when(client.getPlayer()).thenReturn(hero);
        when(hero.getId()).thenReturn(CID);
        Skill skill = new Skill(SKILL);
        skill.addLevelEffect(mock(StatEffect.class));
        when(hero.getSkills()).thenReturn(Map.of(skill, new SkillEntry((byte) 30, 30, -1)));
        try (var factory = mockStatic(SkillFactory.class);
             var service = mockStatic(HexaMatrixService.class)) {
            factory.when(() -> SkillFactory.getSkill(SKILL)).thenReturn(skill);
            dispatch(client, 0, SKILL);
            dispatch(client, 0, CORE);
            service.verify(() -> HexaMatrixService.activate(CID, CORE), times(2));
            verify(client, times(6)).sendPacket(any());
        }
    }

    @Test
    void activationCannotTurnTemporaryOrPartialGrantsIntoPermanentFullLevels() {
        var client = mock(Client.class);
        var hero = mock(Character.class);
        when(client.getPlayer()).thenReturn(hero);
        when(hero.getId()).thenReturn(CID);
        Skill skill = new Skill(SKILL);
        skill.addLevelEffect(mock(StatEffect.class));
        try (var factory = mockStatic(SkillFactory.class);
             var service = mockStatic(HexaMatrixService.class)) {
            factory.when(() -> SkillFactory.getSkill(SKILL)).thenReturn(skill);
            dispatch(client, 0, SKILL);
            when(hero.getSkills()).thenReturn(Map.of(skill, new SkillEntry((byte) 30, 30, Long.MAX_VALUE)));
            dispatch(client, 0, CORE);
            when(hero.getSkills()).thenReturn(Map.of(skill, new SkillEntry((byte) 1, 30, -1)));
            dispatch(client, 0, SKILL);
            service.verifyNoInteractions();
            verify(client, times(6)).sendPacket(any());
        }
    }

    @Test
    void legacyActiveRecordRemainsAvailableToExistingEnforcementPath() {
        var client = mock(Client.class);
        var hero = mock(Character.class);
        when(client.getPlayer()).thenReturn(hero);
        when(hero.getId()).thenReturn(CID);
        Skill skill = new Skill(SKILL);
        skill.addLevelEffect(mock(StatEffect.class));
        try (var factory = mockStatic(SkillFactory.class);
             var service = mockStatic(HexaMatrixService.class)) {
            factory.when(() -> SkillFactory.getSkill(SKILL)).thenReturn(skill);
            dispatch(client, 1, SKILL);
            service.verifyNoInteractions();
            when(hero.getSkillLevel(SKILL)).thenReturn(1);
            dispatch(client, 1, SKILL);
            dispatch(client, 1, CORE);
            service.verify(() -> HexaMatrixService.enforce(CID, CORE, 1, 0), times(2));
        }
    }
}
