package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Job;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.net.packet.InPacket;
import org.gms.server.StatEffect;
import org.gms.server.maps.MapleMap;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.Map;

import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class CloseRangeExpiredSkillTest {
    @Test
    void anExpiredGrantBetweenParseAndHitCountRestoresInputWithoutApplyingDamage() {
        Character hero = mock(Character.class);
        Client client = mock(Client.class);
        when(client.getPlayer()).thenReturn(hero);
        MapleMap map = mock(MapleMap.class);
        when(hero.getMap()).thenReturn(map);
        when(hero.getJob()).thenReturn(Job.DARKKNIGHT);
        Skill skill = new Skill(1341502);
        StatEffect effect = mock(StatEffect.class);
        skill.addLevelEffect(effect);
        var attack = new AbstractDealDamageHandler.AttackInfo();
        attack.skill = skill.getId();
        attack.skilllevel = 1;
        attack.allDamage = Map.of();
        var handler = spy(new CloseRangeDamageHandler());
        InPacket packet = mock(InPacket.class);
        doReturn(attack).when(handler).parseDamage(packet, hero, false, false);
        try (var factory = mockStatic(SkillFactory.class)) {
            factory.when(() -> SkillFactory.getSkill(skill.getId())).thenReturn(skill);
            when(hero.getSkillLevel(skill.getId())).thenReturn(1);
            when(hero.getSkillExpiration(skill)).thenReturn(1L);
            handler.handlePacket(packet, client);
        }
        verify(client).sendPacket(any());
        verify(handler, never()).applyAttack(any(), any(), anyInt());
        verifyNoInteractions(effect);
    }
}
