package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Job;
import org.gms.client.Skill;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.Packet;
import org.gms.server.StatEffect;
import org.gms.server.maps.MapleMap;
import org.gms.service.VCoreSpecial;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class VSkillMoveTest {
    @Test
    void successfulBuffIsBroadcastExactlyOnceAtTheServerLevelAfterPayment() {
        Client client = mock(Client.class);
        Character hero = mock(Character.class);
        MapleMap map = mock(MapleMap.class);
        when(client.getPlayer()).thenReturn(hero);
        when(hero.getMap()).thenReturn(map);
        when(hero.getJob()).thenReturn(Job.HERO);
        when(hero.getId()).thenReturn(123);
        when(hero.getLevel()).thenReturn(200);
        when(hero.isFacingLeft()).thenReturn(true);
        Skill skill = new Skill(400001010);
        when(hero.getSkillLevel(skill.getId())).thenReturn(1);
        StatEffect effect = mock(StatEffect.class);
        when(effect.getCooldown()).thenReturn(3);
        when(effect.canPayVSkillCost(hero)).thenReturn(false, true, true);
        when(effect.applyTo(hero, null)).thenReturn(false, true);
        skill.addLevelEffect(effect);
        try (var special = mockStatic(VCoreSpecial.class)) {
            for (int i = 0; i < 3; i++) {
                InPacket packet = mock(InPacket.class);
                SpecialMoveHandler.castFifthMove(packet, client, hero, skill, 567L);
                if (i < 2) {
                    verifyNoInteractions(map);
                    special.verifyNoInteractions();
                    verify(hero, never()).addCooldown(anyInt(), anyLong(), anyLong());
                }
            }
            special.verify(() -> VCoreSpecial.skill(hero));
            verify(hero).addCooldown(skill.getId(), 567L, 3000L);
            verify(hero, never()).setDojoEnergy(anyInt());
            var broadcast = ArgumentCaptor.forClass(Packet.class);
            verify(map).broadcastMessage(eq(hero), broadcast.capture(), eq(false));
            assertArrayEquals(PacketCreator.showEffect_SkillUse(123, skill.getId(), 200, 1, (byte) 1).getBytes(),
                    broadcast.getValue().getBytes());
        }
    }
}
