package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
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
    void dualShotOnlyAcceptsAnAttackPacket() {
        var client = mock(Client.class);
        var player = mock(Character.class);
        when(client.getPlayer()).thenReturn(player);
        var timing = mock(AutobanManager.class);
        when(player.getAutoBanManager()).thenReturn(timing);
        var packet = mock(InPacket.class);
        when(packet.readInt()).thenReturn(100, 23001000);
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
}
