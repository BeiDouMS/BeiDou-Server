package org.gms.server.weather;

import org.gms.client.Character;
import org.gms.config.GameConfig;
import org.gms.manager.ServerManager;
import org.gms.net.server.coordinator.world.MonsterAggroCoordinator;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterStats;
import org.gms.server.maps.MapleMap;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.context.ApplicationContext;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class WeatherEcologyTest {
    @Test
    void highDamageLeaderSurvivesOneExpiredHitWithoutIntegerOverflow() throws Exception {
        var beans = mock(ApplicationContext.class);
        var boss = mock(Monster.class);
        var map = mock(MapleMap.class);
        var leader = mock(Character.class);
        var other = mock(Character.class);
        when(boss.getMap()).thenReturn(map);
        when(boss.isAlive()).thenReturn(true);
        when(boss.isBoss()).thenReturn(true);
        when(map.getCharacterById(1)).thenReturn(leader);
        when(map.getCharacterById(2)).thenReturn(other);
        when(leader.getId()).thenReturn(1);
        when(other.getId()).thenReturn(2);
        when(leader.isAlive()).thenReturn(true);
        when(other.isAlive()).thenReturn(true);
        try (var app = mockStatic(ServerManager.class); var config = mockStatic(GameConfig.class)) {
            app.when(ServerManager::getApplicationContext).thenReturn(beans);
            var aggro = new MonsterAggroCoordinator();
            config.when(() -> GameConfig.getServerDouble("mob_status_aggro_interval")).thenReturn(1000.0);
            config.when(() -> GameConfig.getServerInt("mob_status_aggro_persistence")).thenReturn(5);
            for (int i = 0; i < 3; i++) {
                aggro.addAggroDamage(boss, 1, Integer.MAX_VALUE);
                aggro.addAggroDamage(boss, 2, 50);
            }
            var expire = MonsterAggroCoordinator.class.getDeclaredMethod("runAggroUpdate", int.class);
            expire.setAccessible(true);
            expire.invoke(aggro, 30);
            aggro.runSortLeadingCharactersAggro();
            assertTrue(aggro.isLeadingCharacterAggro(boss, leader));
            assertFalse(aggro.isLeadingCharacterAggro(boss, other));
        }
    }

    @Test
    void appliesClimateOnceOnlyToOrdinaryFieldsAndMonsters() {
        try (var skies = mockStatic(WeatherService.class); var visibility = mockStatic(WeatherMapVisibility.class)) {
            int id = 104040000;
            MapleMap map = mock(MapleMap.class);
            when(map.getId()).thenReturn(id);
            when(map.usesWeatherEcology()).thenReturn(true);
            visibility.when(() -> WeatherMapVisibility.hasVisibleSky(id)).thenReturn(true);
            var stats = new MonsterStats();
            stats.setHp(100);
            var regular = new Monster(3230102, stats);
            regular.setMap(map);
            for (WeatherProfile sky : WeatherProfile.values()) {
                skies.when(() -> WeatherService.skyForMap(id)).thenReturn(sky.id());
                for (boolean night : new boolean[]{false, true}) {
                    skies.when(WeatherService::isNight).thenReturn(night);
                    int delta = WeatherClimate.spawnIntervalDeltaPct(sky.id(), night);
                    assertEquals(1000 + 10 * delta, WeatherEcology.respawnDelay(regular, 0, 1000));
                    assertEquals(1000, WeatherEcology.respawnDelay(regular, -1, 1000));
                    assertEquals(1000, WeatherEcology.respawnDelay(regular, 180, 1000));
                    assertEquals(WeatherBehaviorManager.effectiveForMap(id).mobAggroMul(), WeatherEcology.attention(regular));
                }
            }
            skies.when(() -> WeatherService.skyForMap(id)).thenReturn(WeatherProfile.BLIZZARD.id());
            skies.when(WeatherService::isNight).thenReturn(false);
            assertEquals(1100, WeatherEcology.respawnDelay(regular, 0, 1000));
            assertEquals(Integer.MAX_VALUE, WeatherEcology.respawnDelay(regular, 0, Integer.MAX_VALUE));
            when(map.isReincarnActive()).thenReturn(true);
            assertEquals(1000, WeatherEcology.respawnDelay(regular, 0, 1000));
            when(map.isReincarnActive()).thenReturn(false);
            stats.setBoss(true);
            var boss = new Monster(8800000, stats);
            boss.setMap(map);
            assertEquals(1000, WeatherEcology.respawnDelay(boss, 0, 1000));
            assertEquals(1.0, WeatherEcology.attention(boss));
            when(map.usesWeatherEcology()).thenReturn(false);
            assertEquals(1000, WeatherEcology.respawnDelay(regular, 0, 1000));
            assertEquals(1.0, WeatherEcology.attention(regular));
        }
    }
}
