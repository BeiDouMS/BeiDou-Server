package org.gms.server.weather;

import org.gms.client.Character;
import org.gms.net.packet.Packet;
import org.gms.net.server.PlayerStorage;
import org.gms.net.server.world.World;
import org.gms.server.maps.MapleMap;
import org.gms.constants.string.CharsetConstants;
import org.gms.manager.ServerManager;
import org.gms.property.ServiceProperty;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.BeforeAll;
import org.springframework.context.ApplicationContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class WeatherDebuffTest {
    private static final int FIELD = 100020000;

    @BeforeAll static void initializePacketCharset() throws ClassNotFoundException {
        var context = mock(ApplicationContext.class);
        var settings = new ServiceProperty();
        settings.setLanguage("zh-CN");
        when(context.getBean(ServiceProperty.class)).thenReturn(settings);
        try (var manager = mockStatic(ServerManager.class)) {
            manager.when(ServerManager::getApplicationContext).thenReturn(context);
            Class.forName(CharsetConstants.class.getName());
        }
    }

    @Test
    void onlyExposedBlizzardsSlowWalkingWithoutChangingPacketLayout() {
        try (var skies = mockStatic(WeatherService.class); var visibility = mockStatic(WeatherMapVisibility.class)) {
            for (boolean exposed : List.of(false, true)) {
                visibility.when(() -> WeatherMapVisibility.hasVisibleSky(FIELD)).thenReturn(exposed);
                for (WeatherProfile profile : WeatherProfile.values()) {
                    skies.when(() -> WeatherService.skyForMap(FIELD)).thenReturn(profile.id());
                    byte[] field = WeatherEffectPackets.syncForMap(FIELD, false).getBytes();
                    byte[] town = WeatherEffectPackets.syncForMap(FIELD, true).getBytes();
                    assertEquals(field.length, town.length);
                    int expected = exposed && profile == WeatherProfile.BLIZZARD ? 0x80 : 0;
                    assertEquals(expected, field[4] & 0x80);
                    assertEquals(expected, town[4] & 0x80);
                    assertNotEquals(0xc0, field[4] & 0xc0);
                }
            }
        }
    }

    @Test
    void weatherAndStatusFollowActualFieldEvenWithinOneGeographicRegion() {
        World world = mock(World.class);
        PlayerStorage storage = mock(PlayerStorage.class);
        when(world.getPlayerStorage()).thenReturn(storage);
        var snow = mock(MapleMap.class);
        var sun = mock(MapleMap.class);
        when(snow.getId()).thenReturn(FIELD);
        when(sun.getId()).thenReturn(FIELD + 1);
        var first = player(snow);
        var second = player(sun);
        var third = player(snow);
        when(storage.getAllCharacters()).thenReturn(List.of(first, second, third));
        try (var skies = mockStatic(WeatherService.class); var visibility = mockStatic(WeatherMapVisibility.class)) {
            visibility.when(() -> WeatherMapVisibility.hasVisibleSky(anyInt())).thenReturn(true);
            skies.when(() -> WeatherService.skyForMap(FIELD)).thenReturn(WeatherProfile.BLIZZARD.id());
            skies.when(() -> WeatherService.skyForMap(FIELD + 1)).thenReturn(WeatherProfile.CLEAR.id());
            WeatherPackets.broadcast(world, false);
            for (Character chr : List.of(first, second, third)) {
                var capture = ArgumentCaptor.forClass(Packet.class);
                verify(chr, times(2)).sendPacket(capture.capture());
                var packets = capture.getAllValues();
                assertEquals(chr == second ? 0 : 5, packets.getFirst().getBytes()[8]);
                assertEquals(chr == second ? 0 : 0x80, packets.getLast().getBytes()[4] & 0x80);
            }
            verify(snow).refreshNocturnalMobs();
            verify(sun).refreshNocturnalMobs();
        }
    }

    private Character player(MapleMap field) {
        var chr = mock(Character.class);
        when(chr.isLoggedInWorld()).thenReturn(true);
        when(chr.getMap()).thenReturn(field);
        int id = field.getId();
        when(chr.getMapId()).thenReturn(id);
        return chr;
    }
}
