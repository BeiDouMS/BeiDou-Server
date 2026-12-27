package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Disease;
import org.gms.client.Job;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.server.StatEffect;
import org.gms.server.maps.MapleMap;
import org.gms.client.autoban.AutobanManager;
import org.gms.manager.ServerManager;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.Packet;
import org.gms.net.server.Server;
import org.gms.support.OfflineSkillContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.context.ApplicationContext;

import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class MercedesMoveTest {
    @Test
    void rangedAndUnsupportedSkillsRejectTheMovePacket() {
        for (int id : new int[]{23001000, 23101000, 23101001, 23100006}) rejectMove(id);
    }

    private static void rejectMove(int id) {
        var client = mock(Client.class);
        var player = mock(Character.class);
        when(client.getPlayer()).thenReturn(player);
        var timing = mock(AutobanManager.class);
        when(player.getAutoBanManager()).thenReturn(timing);
        var packet = mock(InPacket.class);
        when(packet.readInt()).thenReturn(100, id);
        try (var context = mockStatic(ServerManager.class)) {
            var services = mock(ApplicationContext.class);
            context.when(ServerManager::getApplicationContext).thenReturn(services);
            try (var game = mockStatic(Server.class)) {
                var server = mock(Server.class);
                game.when(Server::getInstance).thenReturn(server);
                new SpecialMoveHandler().handlePacket(packet, client);
            }
        }
        verify(client).sendPacket(any(Packet.class));
        verify(packet, times(2)).readInt();
        verifyNoMoreInteractions(packet);
        verify(player).getAutoBanManager();
        verifyNoMoreInteractions(player);
    }

    @Test
    void jumpUsesExactRankAndBodyAndChargesBeforeBroadcastWithoutRequiringWeapons() {
        int id = 23001002;
        var client = mock(Client.class);
        var player = mock(Character.class);
        var map = mock(MapleMap.class);
        var effect = mock(StatEffect.class);
        var jump = new Skill(id);
        jump.addLevelEffect(effect);
        when(client.getPlayer()).thenReturn(player);
        when(player.getAutoBanManager()).thenReturn(mock(AutobanManager.class));
        when(player.getMap()).thenReturn(map);
        when(player.getJob()).thenReturn(Job.MERCEDES1);
        when(player.learnedSkillRank(id)).thenReturn(1);
        when(effect.getX()).thenReturn(380);
        when(effect.getY()).thenReturn(305);
        when(effect.applyTo(player, (java.awt.Point) null)).thenReturn(true);
        try (var context = mockStatic(ServerManager.class);
             var game = mockStatic(Server.class);
             var skills = mockStatic(SkillFactory.class)) {
            var services = mock(ApplicationContext.class);
            context.when(ServerManager::getApplicationContext).thenReturn(services);
            var server = mock(Server.class);
            game.when(Server::getInstance).thenReturn(server);
            skills.when(() -> SkillFactory.getSkill(id)).thenReturn(jump);
            var handler = new SpecialMoveHandler();
            handler.handlePacket(jumpPacket(1, 1), client); // MP 不足
            when(effect.canPayVSkillCost(player)).thenReturn(true);
            handler.handlePacket(jumpPacket(2, 1), client);
            handler.handlePacket(jumpPacket(1, 0), client);
            handler.handlePacket(jumpPacket(1, 6), client);
            when(player.hasDisease(Disease.WEAKEN)).thenReturn(true);
            handler.handlePacket(jumpPacket(1, 1), client);
            when(player.hasDisease(Disease.WEAKEN)).thenReturn(false);
            when(player.skillIsCooling(id)).thenReturn(true);
            handler.handlePacket(jumpPacket(1, 1), client);
            when(player.skillIsCooling(id)).thenReturn(false);
            when(player.learnedSkillRank(id)).thenReturn(0);
            handler.handlePacket(jumpPacket(1, 1), client);
            when(player.learnedSkillRank(id)).thenReturn(1);
            when(effect.getX()).thenReturn(0);
            handler.handlePacket(jumpPacket(1, 1), client);
            when(effect.getX()).thenReturn(380);
            verify(effect, never()).applyTo(player, (java.awt.Point) null);
            verifyNoInteractions(map);
            handler.handlePacket(jumpPacket(1, 1), client);
            var order = inOrder(effect, map);
            order.verify(effect).applyTo(player, (java.awt.Point) null);
            order.verify(map).broadcastMessage(eq(player), any(Packet.class), eq(false));
        }
    }

    private static InPacket jumpPacket(int rank, int remaining) {
        var packet = mock(InPacket.class);
        when(packet.readInt()).thenReturn(100, 23001002);
        when(packet.available()).thenReturn(remaining, 0);
        when(packet.readByte()).thenReturn((byte) rank);
        return packet;
    }
}
