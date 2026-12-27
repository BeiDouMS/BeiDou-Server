package org.gms.service;

import org.gms.client.Character;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.server.StatEffect;
import org.gms.net.packet.Packet;
import org.gms.server.TimerManager;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterStats;
import org.gms.server.maps.MapleMap;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.awt.Point;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;

import static org.gms.service.VCoreRune.*;
import static org.gms.service.VCoreRuneEffects.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class VCoreRuneEffectsTest {
    @Test
    void requestHasNoClaimOpAndBroadcastDoesNotDiscloseThePuzzle() {
        assertFalse(new Request(0, 9, 1, 0, 0, 0).valid());
        assertFalse(new Request(1, 9, 0, 0, 0, 0).valid());
        assertFalse(new Request(2, 9, 1, 1, 4, 0).valid());
        assertFalse(new Request(2, 9, 1, 1, 0, 4).valid());
        assertFalse(new Request(3, 9, 1, 1, 1, 0).valid());
        assertFalse(new Request(4, 9, 1, 1, 0, 0).valid());
        var award = new Reply(WON, 903, 71, 82, 8, -30, 234, 4, "3021", 300000, 240000,
                180000, 8, 0, 30000);
        var packet = ByteBuffer.wrap(VCoreRunePacket.encode(award.broadcast(777)).getBytes()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(43, packet.remaining());
        assertEquals(0x3774, packet.getShort());
        assertEquals(USED, packet.get());
        assertEquals(903, packet.getInt());
        assertEquals(71, packet.getInt());
        assertEquals(777, packet.getInt());
        assertEquals(8, packet.get());
        assertEquals(-30, packet.getShort());
        assertEquals(234, packet.getShort());
        assertEquals(4, packet.get());
        assertEquals(0, packet.getInt());
        assertEquals(RESPAWN, packet.getInt());
        assertEquals(0, packet.getInt());
        assertEquals(BUFF, packet.getInt());
        assertEquals(8, packet.get());
        assertEquals(0, packet.get());
        assertEquals(30000, packet.getInt());
        assertFalse(packet.hasRemaining());
    }

    @Test
    void allElevenTemplatesAndCorrectTimesAreRequiredForTheirTypes() {
        try (var factory = mockStatic(SkillFactory.class)) {
            assertEquals(-1, choose());
            int[] ids = {80002280,80003910,80001756,80001762,80001757,80001878,80002888,80002889,80002890,80003912};
            int[] seconds = {180,180,45,0,45,180,30,30,45,30};
            for (int i = 0; i < ids.length; i++) {
                int id = ids[i];
                var skill = mock(Skill.class);
                var effect = mock(StatEffect.class);
                when(skill.getId()).thenReturn(id);
                when(skill.getMaxLevel()).thenReturn(1);
                when(skill.getEffect(1)).thenReturn(effect);
                when(effect.getDuration()).thenReturn(seconds[i] * 1000);
                factory.when(() -> SkillFactory.getSkill(id)).thenReturn(skill);
            }
            for (int i = 0; i < 9; i++) assertTrue(VCoreRuneEffects.ready(i), "type=" + i);
            factory.when(() -> SkillFactory.getSkill(80001762)).thenReturn(null);
            assertFalse(VCoreRuneEffects.ready(1));
            assertTrue(VCoreRuneEffects.ready(2));
            var shortEffect = SkillFactory.getSkill(80003912).getEffect(1);
            when(shortEffect.getDuration()).thenReturn(29_000);
            assertFalse(VCoreRuneEffects.ready(8));
        }
    }

    @Test
    void transcendenceRequiresAtLeastFiveSecondsAndEligibleTemplate() {
        try (var factory = mockStatic(SkillFactory.class)) {
            var skill = mock(Skill.class);
            factory.when(() -> SkillFactory.getSkill(1121001)).thenReturn(skill);
            assertEquals(4999, limitCooldown(1121001, 4999, true));
            assertEquals(2000, limitCooldown(1121001, 5000, true));
            assertEquals(2000, limitCooldown(1121001, 75000, true));
            assertEquals(5000, limitCooldown(1121001, 5000, false));
            assertEquals(75000, limitCooldown(1121002, 75000, true));
            assertEquals(Long.MAX_VALUE, limitCooldown(1121001, Long.MAX_VALUE, true));
            when(skill.isNotCooltimeReset()).thenReturn(true);
            assertEquals(75000, limitCooldown(1121001, 75000, true));
        }
    }

    private static Monster mob(int id, int x, int y) {
        var m = mock(Monster.class);
        var stats = mock(MonsterStats.class);
        when(m.getId()).thenReturn(1010100);
        when(m.getObjectId()).thenReturn(id);
        when(m.getPosition()).thenReturn(new Point(x, y));
        when(m.isAlive()).thenReturn(true);
        when(m.getStats()).thenReturn(stats);
        return m;
    }

    @Test
    void darknessSpawnsThreeCopiesWithoutChangingTheSourceTemplateAndClampsOverflow() {
        assertEquals(0, VCoreRuneElite.grade(9, 123));
        assertEquals(20, VCoreRuneElite.grade(209, 2));
        assertEquals(24, VCoreRuneElite.grade(210, 3));
        assertEquals(27, VCoreRuneElite.grade(220, 2));
        assertEquals(Integer.MAX_VALUE, VCoreRuneElite.hp(99_999_999, 27));
        assertEquals(Integer.MAX_VALUE, VCoreRuneElite.exp(99_999_999, 27));
        var field = mock(MapleMap.class);
        var original = mob(1, 31, 14);
        when(field.getAllMonsters()).thenReturn(List.of(original));
        var generated = List.of(mob(2, 0, 0), mob(3, 0, 0), mob(4, 0, 0)).iterator();
        int count = VCoreRuneElite.spawn(field, id -> {
            assertEquals(1010100, id);
            var result = generated.next();
            when(result.getLevel()).thenReturn(100);
            when(result.getMaxHp()).thenReturn(300L);
            when(result.getStats().getExp()).thenReturn(1000);
            when(result.getMap()).thenReturn(field);
            return result;
        });
        assertEquals(3, count);
        var elites = ArgumentCaptor.forClass(Monster.class);
        verify(field, times(3)).spawnMonster(elites.capture());
        for (var elite : elites.getAllValues()) {
            verify(elite).setStartingHp(45000);
            verify(elite.getStats()).setExp(38000);
            verify(elite).setPosition(new Point(31, 14));
        }
        verify(original, never()).setStartingHp(anyLong());
        verify(original.getStats(), never()).setExp(anyInt());
    }

    @Test
    void tracesRespectOriginHitBoxesAndPerWaveLimits() {
        var origin = new Point();
        var a = mob(1, 20, 20);
        var b = mob(2, 500, 500);
        var c = mob(3, 510, 500);
        var d = mob(4, -500, -300);
        assertEquals(List.of(a, b), targets(5, origin, List.of(a, b, c)));
        assertEquals(List.of(a, d), targets(6, origin, List.of(a, b, c, d)));
        assertFalse(beam(origin, new Point(1101, 0), new Point(100, 0)));
        assertEquals(3, targets(1, origin, List.of(a, b, c)).size());
        assertEquals(List.of(a, d), targets(8, origin, List.of(a, b, c, d)));
        assertEquals(120, attack(7).delay());
        assertEquals(2000, attack(7).interval());
        assertEquals(4000, attack(1).interval());
        assertEquals(4000, attack(6).interval());
    }

    private static List<ByteBuffer> visuals(MapleMap field) {
        var output = new ArrayList<ByteBuffer>();
        doAnswer(call -> {
            Packet packet = call.getArgument(0);
            var bytes = ByteBuffer.wrap(packet.getBytes()).order(ByteOrder.LITTLE_ENDIAN);
            if (bytes.getShort(0) == 0x3774 && bytes.get(2) == 7) output.add(bytes);
            return null;
        }).when(field).broadcastMessage(any(Packet.class));
        return output;
    }

    @Test
    void impactPacketHasNoChallengeOrRewardAndUsesSignedPosition() {
        var frame = VCoreRunePacket.hit(103000100, 87710, 6, -75, 261);
        var data = ByteBuffer.wrap(frame.getBytes()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(43, data.remaining());
        assertEquals(0x3774, data.getShort());
        assertEquals(7, data.get());
        assertEquals(103000100, data.getInt());
        assertEquals(0, data.getInt());
        assertEquals(87710, data.getInt());
        assertEquals(6, data.get());
        assertEquals(-75, data.getShort());
        assertEquals(261, data.getShort());
        while (data.hasRemaining()) assertEquals(0, data.get());
    }

    @Test
    void impactIsOncePerWaveOrDistinctBoltNeverPerLineOrMiss() {
        for (int type : new int[]{1, 5, 6, 8}) {
            var owner = mock(Character.class);
            var field = mock(MapleMap.class);
            when(owner.getId()).thenReturn(882902);
            when(owner.getMap()).thenReturn(field);
            when(owner.getPosition()).thenReturn(new Point());
            when(owner.isAlive()).thenReturn(true);
            when(owner.isLoggedInWorld()).thenReturn(true);
            when(owner.calculateMaxBaseDamage(0)).thenReturn(100);
            when(field.getCharacterById(882902)).thenReturn(owner);
            var enemies = List.of(mob(90, -30, 0), mob(91, -60, 0), mob(92, -90, 0), mob(93, -90, 0));
            for (var m : enemies) when(field.getMonsterByOid(m.getObjectId())).thenReturn(m);
            when(field.getAllMonsters()).thenReturn(enemies);
            when(field.damageMonster(eq(owner), any(Monster.class), anyLong())).thenReturn(true);
            var visuals = visuals(field);
            try (var tm = mockStatic(TimerManager.class)) {
                var timer = mock(TimerManager.class);
                tm.when(TimerManager::getInstance).thenReturn(timer);
                activate(owner, field, type, new Point());
                var task = ArgumentCaptor.forClass(Runnable.class);
                verify(timer).schedule(task.capture(), eq((long)attack(type).delay()));
                var run = task.getValue();
                run.run();
                int expected = type == 1 ? 3 : 1;
                assertEquals(expected, visuals.size());
                assertEquals(expected, visuals.stream().map(b -> b.getShort(16)).distinct().count());
                for (var data : visuals) {
                    assertEquals(type, data.get(15));
                    assertEquals(882902, data.getInt(11));
                }
                verify(field, times(4 * attack(type).lines())).damageMonster(eq(owner), any(Monster.class), anyLong());
                when(field.damageMonster(eq(owner), any(Monster.class), anyLong())).thenReturn(false);
                run.run();
                assertEquals(expected, visuals.size());
            } finally {
                VCoreRuneEffects.leave(owner);
            }
        }
    }

    @Test
    void transferRunsOnlyAfterRealDamageOncePerCycleAndStopsOnLeave() {
        var owner = mock(Character.class);
        var field = mock(MapleMap.class);
        when(owner.getId()).thenReturn(-882901);
        when(owner.getMap()).thenReturn(field);
        when(owner.isAlive()).thenReturn(true);
        when(owner.isLoggedInWorld()).thenReturn(true);
        when(owner.calculateMaxBaseDamage(0)).thenReturn(100);
        when(field.getCharacterById(-882901)).thenReturn(owner);
        var a = mob(100, 0, 0);
        var b = mob(101, 280, 0);
        var c = mob(102, 560, 0);
        when(field.getMonsterByOid(100)).thenReturn(a);
        when(field.getMonsterByOid(101)).thenReturn(b);
        when(field.getMonsterByOid(102)).thenReturn(c);
        when(field.getAllMonsters()).thenReturn(List.of(a, b, c));
        when(field.damageMonster(eq(owner), any(Monster.class), anyLong())).thenReturn(true);
        var visuals = visuals(field);
        try (var tm = mockStatic(TimerManager.class)) {
            var timer = mock(TimerManager.class);
            tm.when(TimerManager::getInstance).thenReturn(timer);
            activate(owner, field, 7, new Point());
            onAttack(owner, Map.of(100, 0));
            verify(timer, never()).schedule(any(), eq(120L));
            onAttack(owner, Map.of(100, 1));
            onAttack(owner, Map.of(100, 1));
            var task = ArgumentCaptor.forClass(Runnable.class);
            verify(timer).schedule(task.capture(), eq(120L));
            task.getValue().run();
            verify(field, times(5)).damageMonster(owner, a, 1250L);
            verify(timer, times(2)).schedule(task.capture(), eq(120L));
            task.getValue().run();
            verify(field, times(5)).damageMonster(owner, b, 1250L);
            assertEquals(1, visuals.size());
            assertEquals(7, visuals.getFirst().get(15));
            verify(timer, times(3)).schedule(task.capture(), eq(120L));
            VCoreRuneEffects.leave(owner);
            task.getValue().run();
            verify(field, never()).damageMonster(eq(owner), eq(c), anyLong());
        } finally {
            VCoreRuneEffects.leave(owner);
        }
    }
}
