package org.gms.net.server.handlers.login;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.creator.novice.BeginnerCreator;
import org.gms.config.GameConfig;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.Packet;
import org.gms.support.OfflineGameContext;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class CreateCharNameConflictTest {
    private static InPacket request(String name) {
        var packet = mock(InPacket.class);
        when(packet.readString()).thenReturn(name);
        when(packet.readInt()).thenReturn(1, 20000, 30000, 0, 0, 1040002, 1060002, 1072001, 1302000);
        return packet;
    }

    private static void assertReply(Client client, Packet expected) {
        var sent = ArgumentCaptor.forClass(Packet.class);
        verify(client).sendPacket(sent.capture());
        assertArrayEquals(expected.getBytes(), sent.getValue().getBytes());
    }

    private static Client create(String name) {
        var client = mock(Client.class);
        when(client.getAvailableCharacterWorldSlots()).thenReturn((short) 1);
        try (var settings = mockStatic(GameConfig.class)) {
            settings.when(() -> GameConfig.getServerBoolean("enable_adventurers")).thenReturn(true);
            new CreateCharHandler().handlePacket(request(name), client);
        }
        return client;
    }

    @Test void nameClaimedBetweenCheckAndCreationReusesTheNameResponse() {
        String name = "Maple22";
        try (var characters = mockStatic(Character.class)) {
            characters.when(() -> Character.canCreateChar(name)).thenCallRealMethod();
            characters.when(() -> Character.existName(name)).thenReturn(false, true);
            characters.when(() -> Character.getIdByName(name)).thenReturn(42);
            var checking = mock(Client.class);
            new CheckCharNameHandler().handlePacket(request(name), checking);
            assertReply(checking, PacketCreator.charNameResponse(name, false));

            assertReply(create(name), PacketCreator.charNameResponse(name, true));
            characters.verify(() -> Character.canCreateChar(name), times(2));
        }
    }

    @Test void blockedInvalidAndReservedNamesWithoutACharacterKeepTheOriginalError() {
        try (var characters = mockStatic(Character.class)) {
            characters.when(() -> Character.canCreateChar(anyString())).thenCallRealMethod();
            characters.when(() -> Character.existName("Reserved22")).thenReturn(true);
            characters.when(() -> Character.getIdByName(anyString())).thenReturn(-1);
            for (var name : new String[]{"admin22", "Bad!", "Reserved22"}) {
                assertReply(create(name), PacketCreator.deleteCharResponse(0, 9));
            }
        }
    }

    @Test void unrelatedCreationFailureDoesNotQueryOrBlameTheName() {
        try (var creator = mockStatic(BeginnerCreator.class);
             var characters = mockStatic(Character.class)) {
            creator.when(() -> BeginnerCreator.createCharacter(any(), anyString(), anyInt(), anyInt(), anyInt(),
                    anyInt(), anyInt(), anyInt(), anyInt(), anyInt())).thenReturn(-2);
            assertReply(create("Maple22"), PacketCreator.deleteCharResponse(0, 9));
            characters.verify(() -> Character.getIdByName(anyString()), never());
        }
    }
}
