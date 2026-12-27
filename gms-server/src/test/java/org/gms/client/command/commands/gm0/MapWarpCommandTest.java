package org.gms.client.command.commands.gm0;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.manager.ServerManager;
import org.gms.net.server.channel.Channel;
import org.gms.property.ServiceProperty;
import org.gms.server.maps.MapManager;
import org.gms.server.maps.MapleMap;
import org.gms.server.maps.Portal;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.context.ApplicationContext;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class MapWarpCommandTest {
    private final Client client = mock(Client.class);
    private final Character player = mock(Character.class);
    private final MapManager maps = mock(MapManager.class);
    private final MapleMap source = mock(MapleMap.class);
    private final MapleMap target = mock(MapleMap.class);
    private final Portal spawn = mock(Portal.class);
    private final MapWarpCommand command = new MapWarpCommand();

    @BeforeEach void prepare() {
        Channel channel;
        // Channel reads its service settings in a static initializer, even in a command-only test.
        try (var manager = mockStatic(ServerManager.class)) {
            var context = mock(ApplicationContext.class);
            when(context.getBean(ServiceProperty.class)).thenReturn(new ServiceProperty());
            manager.when(ServerManager::getApplicationContext).thenReturn(context);
            channel = mock(Channel.class);
        }
        when(client.getPlayer()).thenReturn(player);
        when(client.getChannelServer()).thenReturn(channel);
        when(channel.getMapFactory()).thenReturn(maps);
        when(player.isAlive()).thenReturn(true);
        when(player.getMap()).thenReturn(source);
        when(player.getMapId()).thenReturn(100000000);
        when(player.getMeso()).thenReturn(100000L);
        when(player.spendMesoTransactionally(eq(100000L), any())).thenReturn(true);
        when(target.getRandomPlayerSpawnpoint()).thenReturn(spawn);
        when(target.getPortal(1)).thenReturn(spawn);
    }

    private void assertNoTravel() {
        verify(player, never()).spendMesoTransactionally(anyLong(), any());
        verify(player, never()).saveLocationOnWarp();
        verify(player, never()).changeMap(any(MapleMap.class), any(Portal.class));
    }

    @Test void allParkTemplatesIncludingLastSlotAreDeniedBeforeLoading() {
        int attempts = 0;
        for (int region : new int[]{952, 953, 954}) {
            int courses = region == 952 ? 6 : region == 953 ? 10 : 7;
            for (int n = 0; n < courses; n++) {
                int base = region * 1_000_000 + n * 10_000;
                for (int stage = 0; stage < 6; stage++) {
                    for (int slot = 0; slot < 16; slot++) {
                        command.execute(client, new String[]{String.valueOf(base + stage * 100 + slot), "1"});
                        attempts++;
                    }
                    assertFalse(MapWarpCommand.requiresAdmission(base + stage * 100 + 16));
                }
                assertFalse(MapWarpCommand.requiresAdmission(base + 600));
            }
            assertFalse(MapWarpCommand.requiresAdmission(region * 1_000_000 + courses * 10_000));
        }
        assertEquals(2208, attempts);
        verify(player, times(attempts)).dropMessage(eq(1), anyString());
        verifyNoInteractions(maps);
        assertNoTravel();
    }

    @Test void missionRematchAndRewardRoomsRequireTheirEntrancesWithOrWithoutPortal() {
        for (int id : new int[]{741020101, 741020102, 741020110, 105100300, 105100301, 105100400, 105100401}) {
            command.execute(client, new String[]{String.valueOf(id)});
            command.execute(client, new String[]{"0" + id, "sp"});
        }
        verify(player, times(14)).dropMessage(eq(1), anyString());
        verifyNoInteractions(maps);
        assertNoTravel();
    }

    @Test void resolvedDestinationIsCheckedBeforeReturnTicketOrPayment() {
        when(maps.getMap(741020100)).thenReturn(target);
        when(target.getId()).thenReturn(741020101);
        command.execute(client, new String[]{"741020100", "1"});
        verify(target, never()).getPortal(anyInt());
        assertNoTravel();
    }

    @Test void ordinaryTownsAndLobbiesKeepTheirPriceAndSpawn() {
        for (int id : new int[]{951000000, 741000000, 741020100, 105100100, 104000000}) {
            when(maps.getMap(id)).thenReturn(target);
            when(target.getId()).thenReturn(id);
            command.execute(client, new String[]{String.valueOf(id), "1"});
        }
        verify(player, times(5)).spendMesoTransactionally(eq(100000L), any());
        verify(player, times(5)).saveLocationOnWarp();
        verify(player, times(5)).changeMap(target, spawn);
    }

    @Test void existingSourceRestrictionsStayInForceAndGmTravelIsUnchanged() {
        when(player.getMapId()).thenReturn(954060000);
        when(source.getFieldLimit()).thenReturn(336124);
        when(maps.getMap(951000000)).thenReturn(target);
        when(target.getId()).thenReturn(951000000);
        command.execute(client, new String[]{"951000000"});
        assertNoTravel();
        when(player.getMapId()).thenReturn(951000000);
        when(source.getFieldLimit()).thenReturn(8986732);
        when(player.isGM()).thenReturn(true);
        when(maps.getMap(954060000)).thenReturn(target);
        when(target.getId()).thenReturn(954060000);
        command.execute(client, new String[]{"954060000", "1"});
        verify(player).changeMap(target, spawn);
        verify(player).spendMesoTransactionally(eq(100000L), any());
    }
}
