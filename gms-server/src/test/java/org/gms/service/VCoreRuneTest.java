package org.gms.service;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.net.server.channel.Channel;
import org.gms.manager.ServerManager;
import org.gms.property.ServiceProperty;
import org.springframework.context.ApplicationContext;
import org.gms.net.packet.Packet;
import org.gms.server.StatEffect;
import org.gms.server.TimerManager;
import org.gms.server.maps.Foothold;
import org.gms.server.maps.FootholdTree;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterStats;
import org.gms.server.life.SpawnPoint;
import org.gms.server.maps.MapManager;
import org.gms.server.maps.MapleMap;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.awt.Point;
import java.util.ArrayList;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.gms.service.VCoreRune.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class VCoreRuneTest {
    private static final long NOW = 1_800_000_000_000L;
    private final Engine engine = new Engine(() -> 0);
    private final MapleMap map = mock(MapleMap.class);

    private Character player(int id, MapleMap field) {
        Character chr = mock(Character.class);
        Client client = mock(Client.class);
        when(chr.getId()).thenReturn(id);
        when(chr.isAlive()).thenReturn(true);
        when(chr.isLoggedInWorld()).thenReturn(true);
        when(chr.getClient()).thenReturn(client);
        when(chr.getMap()).thenReturn(field);
        when(client.getPlayer()).thenReturn(chr);
        return chr;
    }

    private Actor actor(int id, MapleMap field) {
        return Actor.capture(player(id, field));
    }

    private Reply sync(Actor who, int type, long now) {
        return engine.advance(who, new Request(0, who.mapId(), 0, 0, 0, 0), 0,
                new Spawn(type, who.x(), who.y()), now);
    }

    private Reply start(Actor who, int type, long now) {
        var state = sync(who, type, now);
        return engine.advance(who, new Request(1, who.mapId(), state.stone(), 0, 0, 0), 0, null, now);
    }

    private Request input(Reply puzzle, int index) {
        return new Request(2, puzzle.mapId(), puzzle.stone(), puzzle.attempt(), index, puzzle.pattern().charAt(index) - '0');
    }

    private Reply play(Actor who, Reply puzzle, int step, long now) {
        return engine.advance(who, input(puzzle, step), 0, null, now);
    }

    private Reply firstThree(Actor who, int type) {
        var puzzle = start(who, type, NOW);
        assertEquals(BEGIN, puzzle.op());
        for (int i = 0; i < 3; i++) {
            var ack = play(who, puzzle, i, NOW + i + 1);
            assertEquals(STEP, ack.op());
            assertEquals(i + 1, ack.step());
        }
        return puzzle;
    }

    @Test
    void fourthDirectionAwardsOnceAndSeparatesCharacterMapAndExperienceDurations() {
        var hero = actor(-872001, map);
        var puzzle = firstThree(hero, 0);
        assertEquals("2300", puzzle.pattern());
        long time = NOW + 4;
        var award = play(hero, puzzle, 3, time);
        assertEquals(WON, award.op());
        assertEquals(RESPAWN, award.remaining());
        assertEquals(COOLDOWN, award.cooldown());
        assertEquals(BUFF, award.buff());
        assertEquals(MISSING, play(hero, puzzle, 3, time).reason());
        assertEquals(100, engine.bonus(hero.id(), time + BUFF - 1));
        assertEquals(0, engine.bonus(hero.id(), time + BUFF));
        engine.leave(hero.chr());
        var reconnect = actor(hero.id(), mock(MapleMap.class));
        assertEquals(COOLING, start(reconnect, 2, time + COOLDOWN - 1).reason());
        assertEquals(BEGIN, start(reconnect, 2, time + COOLDOWN).op());
        var second = actor(-872002, map);
        assertEquals(0, sync(second, 3, time + RESPAWN - 1).stone());
        assertTrue(engine.canRespawn(map, puzzle.stone(), time + RESPAWN));
        assertNotEquals(puzzle.stone(), start(second, 3, time + RESPAWN).stone());
    }

    @Test
    void resetTimeoutWrongDirectionReplayAndCompletionWithoutPuzzleNeverAward() {
        var hero = actor(-872003, map);
        assertEquals(INVALID, engine.advance(hero, null, 0, null, NOW).reason());
        var puzzle = firstThree(hero, 0);
        assertEquals(WRONG, play(hero, puzzle, 2, NOW + 4).reason());
        assertEquals(CHANGED, play(hero, puzzle, 3, NOW + 5).reason());
        var again = start(hero, 0, NOW + 6);
        assertEquals("2311", again.pattern());
        assertEquals(CHANGED, play(hero, puzzle, 3, NOW + 7).reason());
        assertEquals(WRONG, engine.advance(hero, new Request(2, 0, again.stone(), again.attempt(), 0, 3),
                0, null, NOW + 8).reason());
        assertEquals(0, engine.bonus(hero.id(), NOW + 8));
        var other = actor(-872004, map);
        puzzle = firstThree(other, 0);
        assertEquals(3, sync(other, 0, NOW + TIMEOUT - 1).step());
        assertEquals(EXPIRED, play(other, puzzle, 3, NOW + TIMEOUT).reason());
        assertEquals(0, engine.bonus(other.id(), NOW + TIMEOUT));
    }

    @Test
    void switchingFieldConnectionOwnerOrDeathDiscardsTheAttempt() {
        var hero = actor(-872005, map);
        var puzzle = firstThree(hero, 0);
        var changedMap = new Actor(hero.chr(), hero.client(), mock(MapleMap.class), hero.id(), 0, 0, 0);
        assertEquals(CHANGED, play(changedMap, puzzle, 3, NOW + 4).reason());
        assertEquals(CHANGED, play(hero, puzzle, 3, NOW + 5).reason());
        puzzle = firstThree(hero, 0);
        assertEquals(SESSION, engine.advance(hero, input(puzzle, 3), SESSION, null, NOW + 4).reason());
        assertEquals(CHANGED, play(hero, puzzle, 3, NOW + 5).reason());
        puzzle = firstThree(hero, 0);
        var changedClient = new Actor(hero.chr(), mock(Client.class), map, hero.id(), 0, 0, 0);
        assertEquals(CHANGED, play(changedClient, puzzle, 3, NOW + 4).reason());
        puzzle = firstThree(hero, 0);
        var reconnect = actor(hero.id(), map);
        assertEquals(CHANGED, play(reconnect, puzzle, 3, NOW + 4).reason());
        var replacement = firstThree(reconnect, 0);
        engine.leave(hero.chr());
        assertEquals(WON, play(reconnect, replacement, 3, NOW + 5).op());
    }

    @Test
    void distanceAndMapBoundOnEveryStepAndTimeoutOnlyScheduledOnce() {
        var hero = actor(-872013, map);
        var puzzle = start(hero, 4, NOW);
        assertTrue(engine.reserveTimeout(hero, puzzle.attempt()));
        assertEquals(puzzle.attempt(), start(hero, 4, NOW + 1).attempt());
        assertFalse(engine.reserveTimeout(hero, puzzle.attempt()));
        var far = new Actor(hero.chr(), hero.client(), map, hero.id(), hero.mapId(), hero.x() - 101, hero.y());
        assertEquals(FAR, play(far, puzzle, 0, NOW + 2).reason());
        assertNull(engine.timeout(hero, puzzle.attempt(), NOW + TIMEOUT));
        var retry = start(hero, 4, NOW + 10);
        assertEquals(CHANGED, engine.advance(hero, new Request(2, 111, retry.stone(), retry.attempt(), 0, 1),
                0, null, NOW + 11).reason());
        assertEquals(CANCEL, engine.advance(hero, new Request(3, 0, retry.stone(), retry.attempt(), 0, 0),
                0, null, NOW + 12).reason());
        assertEquals(CHANGED, play(hero, retry, 0, NOW + 14).reason());
        var later = start(hero, 4, NOW + 15);
        assertNull(engine.timeout(hero, later.attempt(), NOW + TIMEOUT + 14));
        assertEquals(EXPIRED, engine.timeout(hero, later.attempt(), NOW + TIMEOUT + 15).reason());
    }

    @Test
    void simultaneousFinishesClaimTheSameStoneExactlyOnce() throws Exception {
        var one = actor(-872009, map);
        var two = actor(-872010, map);
        var wait = actor(-872014, map);
        var a = firstThree(one, 0);
        var b = firstThree(two, 1);
        var idle = start(wait, 2, NOW + 3);
        assertEquals(a.stone(), b.stone());
        assertEquals(a.type(), b.type());
        var barrier = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {
                barrier.await(5, TimeUnit.SECONDS);
                return play(one, a, 3, NOW + 4).op() == WON;
            });
            var second = executor.submit(() -> {
                barrier.await(5, TimeUnit.SECONDS);
                return play(two, b, 3, NOW + 4).op() == WON;
            });
            assertNotEquals(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
        }
        assertEquals(100, engine.bonus(one.id(), NOW + 5) + engine.bonus(two.id(), NOW + 5));
        assertNull(engine.timeout(wait, idle.attempt(), NOW + TIMEOUT + 5));
    }

    @Test
    void allNineRewardsSeparateBlessingSkillAndMapScopedShortEffects() {
        int[] durations = {0,45,45,0,180,30,30,45,30};
        for (int type = 0; type < 9; type++) {
            var hero = actor(-873000 - type, mock(MapleMap.class));
            var puzzle = firstThree(hero, type);
            var award = play(hero, puzzle, 3, NOW + 4);
            assertEquals(type, award.buffType());
            assertEquals(durations[type] * 1000, award.effect());
            assertEquals(type == 8 ? 200 : 100, engine.bonus(hero.id(), NOW + 5));
            assertEquals(type == 4, engine.skillActive(hero.id(), NOW + 5));
            assertFalse(engine.skillActive(hero.id(), NOW + 4 + BUFF));
            engine.leave(hero.chr());
            var status = sync(hero, type, NOW + 5);
            assertEquals(0, status.effect());
            assertFalse(engine.skillActive(hero.id(), NOW + 5));
        }
    }

    private Monster fieldFor(Character hero, MockedStatic<SkillFactory> skills) {
        var client = hero.getClient();
        // Channel 静态字段需要 ServiceProperty，离线运行时不启动真实频道或改写全局上下文。
        Channel channel;
        if (ServerManager.getApplicationContext() == null) {
            try (var server = mockStatic(ServerManager.class)) {
                var context = mock(ApplicationContext.class);
                when(context.getBean(ServiceProperty.class)).thenReturn(new ServiceProperty());
                server.when(ServerManager::getApplicationContext).thenReturn(context);
                channel = mock(Channel.class);
            }
        } else {
            channel = mock(Channel.class);
        }
        var maps = mock(MapManager.class);
        var spawn = mock(SpawnPoint.class);
        var mob = mock(Monster.class);
        var stats = mock(MonsterStats.class);
        var skill = mock(Skill.class);
        var effect = mock(StatEffect.class);
        int id = hero.getId();
        when(map.getId()).thenReturn(100000001);
        when(map.getCharacterById(id)).thenReturn(hero);
        when(client.getChannelServer()).thenReturn(channel);
        when(channel.getMapFactory()).thenReturn(maps);
        when(maps.getMaps()).thenReturn(Map.of(100000001, map));
        Point position = new Point(0, 5);
        when(hero.getPosition()).thenReturn(position);
        when(map.findClosestSpawnpoint(position)).thenReturn(spawn);
        when(map.getAllMonsters()).thenReturn(List.of(mob));
        when(hero.getLevel()).thenReturn(200);
        when(mob.isAlive()).thenReturn(true);
        when(mob.getStats()).thenReturn(stats);
        when(mob.getLevel()).thenReturn(200);
        when(skill.getId()).thenReturn(SKILL);
        when(skill.getMaxLevel()).thenReturn(1);
        when(skill.getEffect(1)).thenReturn(effect);
        when(effect.getDuration()).thenReturn(180_000);
        skills.when(() -> SkillFactory.getSkill(SKILL)).thenReturn(skill);
        return mob;
    }

    @Test
    void fieldEligibilityChecksTheTemplateSpawnBossAndMinimumLevel() {
        var hero = player(-872011, map);
        try (var skills = mockStatic(SkillFactory.class)) {
            assertFalse(ready());
            var mob = fieldFor(hero, skills);
            assertTrue(ready());
            assertEquals(0, eligible(Actor.capture(hero), new ArrayList<>()));
            when(hero.getLevel()).thenReturn(199);
            assertEquals(LEVEL, eligible(Actor.capture(hero), new ArrayList<>()));
            when(hero.getLevel()).thenReturn(200);
            when(mob.isBoss()).thenReturn(true);
            assertEquals(FIELD, eligible(Actor.capture(hero), new ArrayList<>()));
            when(mob.isBoss()).thenReturn(false);
            when(map.isTown()).thenReturn(true);
            assertEquals(FIELD, eligible(Actor.capture(hero), new ArrayList<>()));
            when(map.isTown()).thenReturn(false);
            when(map.findClosestSpawnpoint(any())).thenReturn(null);
            assertEquals(FIELD, eligible(Actor.capture(hero), new ArrayList<>()));
        }
    }

    @Test
    void nativeChallengeRejectsCommandAnswersAndAwardsExactlyOneRuneEvent() {
        var hero = player(-872012, map);
        try (var skills = mockStatic(SkillFactory.class); var special = mockStatic(VCoreSpecial.class);
             var effects = mockStatic(VCoreRuneEffects.class, CALLS_REAL_METHODS);
             var timer = mockStatic(TimerManager.class)) {
            effects.when(VCoreRuneEffects::choose).thenReturn(0);
            var timers = mock(TimerManager.class);
            timer.when(TimerManager::getInstance).thenReturn(timers);
            var mob = fieldFor(hero, skills);
            when(hero.getMapId()).thenReturn(100000001);
            var tree = mock(FootholdTree.class);
            when(map.getFootholds()).thenReturn(tree);
            when(mob.getPosition()).thenReturn(new Point(0, 5));
            when(tree.findBelow(any())).thenReturn(new Foothold(new Point(-10, 5), new Point(10, 5), 1));
            command(hero, new String[]{"rune", "finish"});
            var packets = ArgumentCaptor.forClass(Packet.class);
            verify(hero).sendPacket(packets.capture());
            var state = ByteBuffer.wrap(packets.getValue().getBytes()).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals(43, state.remaining());
            assertEquals(0x3774, state.getShort());
            assertEquals(SYNC, state.get());
            int field = state.getInt(), stone = state.getInt();
            assertTrue(stone > 0);
            handle(hero, new Request(1, field, stone, 0, 0, 0));
            verify(hero, times(2)).sendPacket(packets.capture());
            var puzzle = ByteBuffer.wrap(packets.getValue().getBytes()).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals(BEGIN, puzzle.get(2));
            int attempt = puzzle.getInt(11);
            for (int i = 0; i < 4; i++) command(hero, new String[]{"rune", String.valueOf(i + 1), "下"});
            special.verifyNoInteractions();
            for (int i = 0; i < 3; i++) handle(hero, new Request(2, field, stone, attempt, i, puzzle.get(21 + i)));
            special.verifyNoInteractions();
            assertEquals(0, experiencePercent(hero));
            var finish = new Request(2, field, stone, attempt, 3, puzzle.get(24));
            handle(hero, finish);
            handle(hero, finish);
            special.verify(() -> VCoreSpecial.rune(hero), times(1));
            assertEquals(100, experiencePercent(hero));
            verify(map).broadcastPacket(eq(hero), any(Packet.class));
        } finally {
            leave(hero);
        }
    }
}
