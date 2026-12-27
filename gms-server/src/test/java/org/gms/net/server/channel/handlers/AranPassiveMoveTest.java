package org.gms.net.server.channel.handlers;

import org.gms.client.AranTraining;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.autoban.AutobanManager;
import org.gms.manager.ServerManager;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.Packet;
import org.gms.net.server.Server;
import org.gms.server.VSkillCast;
import org.gms.support.OfflineSkillContext;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationContext;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class AranPassiveMoveTest {
    private final Client client = mock(Client.class);
    private final Character player = mock(Character.class);
    private final InPacket input = mock(InPacket.class);

    private void send(int id) {
        when(client.getPlayer()).thenReturn(player);
        when(player.getAutoBanManager()).thenReturn(mock(AutobanManager.class));
        when(input.readInt()).thenReturn(100, id);
        when(input.readByte()).thenReturn((byte) 1);
        try (var context = mockStatic(ServerManager.class)) {
            context.when(ServerManager::getApplicationContext).thenReturn(mock(ApplicationContext.class));
            try (var game = mockStatic(Server.class)) {
                var server = mock(Server.class);
                game.when(Server::getInstance).thenReturn(server);
                new SpecialMoveHandler().handlePacket(input, client);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {AranTraining.COMBO, AranTraining.BEYOND_I, AranTraining.RUSH,
            AranTraining.BEYOND_II, AranTraining.HYPER})
    void staleKeyCannotCastLearnedPassive(int id) {
        try (var skills = mockStatic(SkillFactory.class); var casts = mockStatic(VSkillCast.class)) {
            send(id);
            skills.verifyNoInteractions();
            casts.verifyNoInteractions();
        }
        verify(input, times(2)).readInt();
        verifyNoMoreInteractions(input);
        verify(player).getAutoBanManager();
        verifyNoMoreInteractions(player);
        var reply = ArgumentCaptor.forClass(Packet.class);
        verify(client).sendPacket(reply.capture());
        assertArrayEquals(PacketCreator.enableActions().getBytes(), reply.getValue().getBytes());
    }

    @ParameterizedTest
    @ValueSource(ints = {AranTraining.MAXIMUM, AranTraining.BEYOND_III})
    void activeCommandStillReachesServerStanceValidation(int id) {
        try (var skills = mockStatic(SkillFactory.class); var casts = mockStatic(VSkillCast.class)) {
            var skill = new Skill(id);
            skills.when(() -> SkillFactory.getSkill(id)).thenReturn(skill);
            casts.when(() -> VSkillCast.handles(id)).thenReturn(true);
            send(id);
            casts.verify(() -> VSkillCast.use(eq(player), eq(id), anyLong()));
        }
    }
}
