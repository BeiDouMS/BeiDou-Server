package org.gms.server.weather;

import org.gms.client.Character;
import org.gms.config.GameConfig;
import org.gms.net.server.coordinator.world.MonsterAggroCoordinator;
import org.gms.scripting.event.EventInstanceManager;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterStats;
import org.gms.server.life.SpawnPoint;
import org.gms.server.maps.MapleMap;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.awt.Point;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 真实 Monster、旧地区表和立足点，地图与时间由测试提供，不加载资源或连接数据库。 */
@ExtendWith(OfflineGameContext.class)
class NocturnalMobServiceTest {
    private static Monster monster(int id) {
        MonsterStats stats = new MonsterStats();
        stats.setHp(300);
        return new Monster(id, stats);
    }

    private static SpawnPoint anchor(int n, int time, boolean blocked, int fh) {
        var anchor = mock(SpawnPoint.class);
        when(anchor.getPosition()).thenReturn(new Point(35 * n, 190));
        when(anchor.getFh()).thenReturn(fh);
        when(anchor.getDenySpawn()).thenReturn(blocked);
        when(anchor.getMobTime()).thenReturn(time);
        return anchor;
    }

    static final class Scene {
        final NocturnalMobService service = new NocturnalMobService(NocturnalMobServiceTest::monster);
        final MapleMap map = mock(MapleMap.class);
        final Map<Integer, Monster> monsters = new HashMap<>();
        final List<SpawnPoint> anchors = new ArrayList<>();
        final AtomicInteger next = new AtomicInteger(200);

        Scene(int id) {
            var character = mock(Character.class);
            when(map.getCharacters()).thenReturn(List.of(character));
            when(map.getId()).thenReturn(id);
            when(map.getSummonState()).thenReturn(true);
            when(map.usesWeatherEcology()).thenReturn(true);
            when(map.getMonsterByOid(anyInt())).thenAnswer(it -> monsters.get(it.<Integer>getArgument(0)));
            doAnswer(it -> {
                Monster mob = it.getArgument(0);
                mob.setObjectId(next.incrementAndGet());
                monsters.put(mob.getObjectId(), mob);
                return null;
            }).when(map).spawnMonster(any(Monster.class));
            doAnswer(it -> {
                Monster mob = it.getArgument(0);
                assertTrue(NocturnalMobService.isVisitor(mob));
                assertSame(mob, monsters.remove(mob.getObjectId()));
                return null;
            }).when(map).killMonster(any(Monster.class), isNull(), eq(false), eq(0));
            for (int n = 1; n <= 9; ++n) {
                anchors.add(anchor(n, 0, false, n));
            }
        }

        void tick() {
            service.refresh(map, () -> anchors);
        }
    }

    @ParameterizedTest
    @CsvSource({
            "100020000, 3, 5, 2300100, 2300100",
            "101010000, 4, 6, 3000001, 3230101",
            "102010000, 3, 4, 3210100, 3210100",
            "103010000, 3, 5, 2130103, 2130103",
            "104040000, 3, 5, 3230102, 3230102"
    })
    void poolCapRefillAndDawn(int id, int min, int max, int a, int b) {
        try (var time = mockStatic(WeatherService.class); var visibility = mockStatic(WeatherMapVisibility.class)) {
            visibility.when(() -> WeatherMapVisibility.hasVisibleSky(id)).thenReturn(true);
            var scene = new Scene(id);
            scene.tick();
            assertFalse(scene.service.active());
            time.when(WeatherService::isNight).thenReturn(true);
            scene.tick();
            int count = scene.monsters.size();
            assertTrue(count >= min && count <= max);
            var initial = Map.copyOf(scene.monsters);
            scene.tick();
            assertEquals(initial, scene.monsters);
            for (Monster mob : scene.monsters.values()) {
                assertTrue(NocturnalMobService.isVisitor(mob));
                assertTrue(mob.getId() == a || mob.getId() == b);
                assertEquals(35 * mob.getFh(), mob.getPosition().x);
            }
            // 模拟旧 OID 已由相同 ID 的普通怪复用。
            int reused = scene.monsters.keySet().iterator().next();
            Monster regular = monster(a);
            regular.setObjectId(reused);
            scene.monsters.put(reused, regular);
            scene.tick();
            assertEquals(count + 1, scene.monsters.size());
            assertFalse(NocturnalMobService.isVisitor(regular));
            time.when(WeatherService::isNight).thenReturn(false);
            scene.tick();
            scene.tick();
            assertFalse(scene.service.active());
            assertEquals(Map.of(reused, regular), scene.monsters);
            verify(scene.map, times(count)).killMonster(any(), isNull(), eq(false), eq(0));
        }
    }

    @Test
    void forbiddenOrClosedSpawnsDoNotUseOrdinaryMobSlots() {
        try (var time = mockStatic(WeatherService.class); var visibility = mockStatic(WeatherMapVisibility.class)) {
            time.when(WeatherService::isNight).thenReturn(true);
            var scene = new Scene(104040000);
            when(scene.map.usesWeatherEcology()).thenReturn(false);
            scene.tick();
            assertTrue(scene.monsters.isEmpty()); // 室内
            visibility.when(() -> WeatherMapVisibility.hasVisibleSky(anyInt())).thenReturn(true);
            var outOfArea = new Scene(200000000);
            outOfArea.tick();
            assertTrue(outOfArea.monsters.isEmpty());
            when(scene.map.usesWeatherEcology()).thenReturn(true);
            scene.anchors.clear();
            var bossPoint = anchor(6, 0, false, 6);
            when(bossPoint.isBossSpawn()).thenReturn(true);
            scene.anchors.add(bossPoint);
            scene.anchors.addAll(List.of(anchor(1, -1, false, 1), anchor(2, 180, false, 2),
                    anchor(3, 0, true, 3), anchor(4, 0, false, 0)));
            scene.tick();
            assertFalse(scene.service.active());
            scene.anchors.add(anchor(5, 0, false, 5));
            scene.anchors.add(anchor(5, 0, false, 5));
            scene.tick();
            scene.tick();
            assertEquals(1, scene.monsters.size());
            for (SpawnPoint sp : scene.anchors) {
                verify(sp, never()).getMonster();
            }
            scene.anchors.clear();
            scene.tick();
            assertTrue(scene.monsters.isEmpty());
        }
    }

    @Test
    void realMapGatesBlockTownEventInstanceIndoorAndScriptedFields() {
        try (var visibility = mockStatic(WeatherMapVisibility.class);
             var aggro = mockConstruction(MonsterAggroCoordinator.class)) {
            MapleMap map = new MapleMap(104040000, 0, 1, 104000000, 1f);
            assertFalse(map.usesWeatherEcology());
            visibility.when(() -> WeatherMapVisibility.hasVisibleSky(anyInt())).thenReturn(true);
            assertTrue(map.usesWeatherEcology());
            map.setTown(true);
            assertFalse(map.usesWeatherEcology());
            map.setTown(false);
            map.setEventInstance(mock(EventInstanceManager.class));
            assertFalse(map.usesWeatherEcology());
            map.setEventInstance(null);
            map.setTimeLimit(60);
            assertFalse(map.usesWeatherEcology());
            map.setTimeLimit(-1);
            map.setMobCapacity(30);
            assertFalse(map.usesWeatherEcology());
            map.setMobCapacity(-1);
            map.allowSummonState(false);
            assertFalse(map.usesWeatherEcology());
            map.allowSummonState(true);
            map.setFieldType(4);
            assertFalse(map.usesWeatherEcology());
            map.setFieldType(0);
            assertTrue(map.usesWeatherEcology());
        }
    }

    @Test
    void realMapSpawnDamageAndDawnLeaveOrdinaryPopulationUntouched() {
        try (var time = mockStatic(WeatherService.class); var visibility = mockStatic(WeatherMapVisibility.class);
             var config = mockStatic(GameConfig.class); var aggro = mockConstruction(MonsterAggroCoordinator.class)) {
            time.when(WeatherService::isNight).thenReturn(true);
            visibility.when(() -> WeatherMapVisibility.hasVisibleSky(anyInt())).thenReturn(true);
            var player = mock(Character.class);
            when(player.getId()).thenReturn(5);
            when(player.isLoggedInWorld()).thenReturn(true);
            var map = spy(new MapleMap(104040000, 0, 1, 104000000, 1f));
            doReturn(List.of(player)).when(map).getCharacters();
            doReturn(Map.of(5, player)).when(map).getMapPlayers();
            var regular = monster(3230102);
            regular.setPosition(new Point(10, 100));
            map.spawnMonster(regular);
            assertEquals(1, map.getSpawnedMonstersOnMap());
            var service = new NocturnalMobService(NocturnalMobServiceTest::monster);
            var spots = List.of(anchor(1, 0, false, 4), anchor(2, 0, false, 5));
            service.refresh(map, () -> spots);
            assertEquals(3, map.getAllMonsters().size());
            assertEquals(1, map.getSpawnedMonstersOnMap());
            Monster visitor = map.getAllMonsters().stream().filter(NocturnalMobService::isVisitor)
                    .findFirst().orElseThrow();
            assertFalse(visitor.damage(player, 37, false));
            assertEquals(263L, visitor.getHp());
            time.when(WeatherService::isNight).thenReturn(false);
            service.refresh(map, () -> spots);
            assertEquals(List.of(regular), map.getAllMonsters());
            assertEquals(1, map.getSpawnedMonstersOnMap());
            verify(player, never()).raiseQuestMobCount(anyInt());
            map.killMonster(regular, null, false, 0);
            assertEquals(0, map.getSpawnedMonstersOnMap());
        }
    }

    @Test
    void emptyMapAndDisposalAreIsolatedAcrossChannels() {
        try (var time = mockStatic(WeatherService.class); var visibility = mockStatic(WeatherMapVisibility.class)) {
            time.when(WeatherService::isNight).thenReturn(true);
            visibility.when(() -> WeatherMapVisibility.hasVisibleSky(anyInt())).thenReturn(true);
            var one = new Scene(104040000);
            var two = new Scene(104040000);
            one.tick();
            two.tick();
            one.service.onLeave(one.map);
            assertFalse(one.monsters.isEmpty());
            when(one.map.getCharacters()).thenReturn(List.of());
            one.service.onLeave(one.map);
            assertTrue(one.monsters.isEmpty());
            assertFalse(two.monsters.isEmpty());
            two.service.close();
            two.monsters.clear();
            two.tick();
            assertTrue(two.monsters.isEmpty());
        }
    }
}
