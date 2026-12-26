package org.gms.net.server.channel.handlers;

import org.gms.client.BuffStat;
import org.gms.client.CannoneerSlumber;
import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.combat.element.ElementalEnchantService;
import org.gms.combat.stat.CombatStatProfile;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.Packet;
import org.gms.net.server.coordinator.world.MonsterAggroCoordinator;
import org.gms.server.VSkillCast;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterHit;
import org.gms.server.life.MonsterListener;
import org.gms.server.life.MonsterStats;
import org.gms.server.maps.MapleMap;
import org.gms.server.weather.WeatherElementDamage;
import org.gms.server.weather.WeatherMapVisibility;
import org.gms.service.VCoreEvents;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;

import java.awt.Point;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class SimultaneousHitSettlementTest {
    private static final int OID = 901;
    private final MapleMap map = mock(MapleMap.class);
    private final Map<Integer, MonsterHit> receipts = new ConcurrentHashMap<>();
    private final MonsterListener listener = mock(MonsterListener.class);

    private Character attacker(int id) {
        var player = mock(Character.class);
        when(player.getId()).thenReturn(id);
        when(player.getMap()).thenReturn(map);
        when(player.isAlive()).thenReturn(true);
        when(player.getJob()).thenReturn(Job.BEGINNER);
        when(player.getPosition()).thenReturn(new Point(90, 120));
        when(player.getBuffedValue(any(BuffStat.class))).thenReturn(null);
        when(player.getCombatStatProfile()).thenReturn(CombatStatProfile.EMPTY);
        when(player.computeEffectiveDamageCap()).thenReturn(10_000L);
        when(player.cannonSlumber()).thenReturn(new CannoneerSlumber());
        when(player.isBattleStatsActive()).thenReturn(true);
        when(map.getCharacterById(id)).thenReturn(player);
        return player;
    }

    private Monster target(int remaining) {
        when(map.getAggroCoordinator()).thenReturn(mock(MonsterAggroCoordinator.class));
        var stats = new MonsterStats();
        stats.setHp(200);
        stats.setBbox(-10, -10, 10, 10);
        var mob = new Monster(100100, stats) {
            // 离线地图没有频道的替身术刷新队列。保留真实扣血、仇恨登记与血条反馈。
            @Override public void aggroUpdatePuppetVisibility() {}
        };
        mob.setObjectId(OID);
        mob.setPosition(new Point(95, 120));
        mob.setMap(map);
        mob.addHp(remaining - mob.getHp());
        mob.addListener(listener);
        when(map.getMonsterByOid(OID)).thenReturn(mob);

        // 两次普通攻击都已查到同一只活怪。只在真实扣血之前会合，不在怪物锁内等待。
        var ready = new CyclicBarrier(2);
        doAnswer(call -> {
            var player = call.<Character>getArgument(0);
            ready.await(30, TimeUnit.SECONDS);
            var result = (MonsterHit) call.callRealMethod();
            assertNull(receipts.putIfAbsent(player.getId(), result));
            return result;
        }).when(map).hitMonster(any(), eq(mob), anyLong());
        doCallRealMethod().when(map).hitMonster(any(), eq(mob), anyLong(), eq(false));
        doAnswer(call -> {
            assertEquals(0, mob.getHp());
            mob.disposeMapObject();
            return null;
        }).when(map).killMonster(eq(mob), any(), eq(true));
        return mob;
    }

    private MonsterHit attack(Character player, List<Long> lines) {
        var attack = new AbstractDealDamageHandler.AttackInfo();
        attack.numAttacked = 1;
        attack.numDamage = lines.size();
        attack.allDamage = Map.of(OID, lines);
        // 静态替身按线程生效。分别验证两人的五转和核心回调，包括抢杀失败时的零次回调。
        try (var casts = mockStatic(VSkillCast.class);
             var cores = mockStatic(VCoreEvents.class);
             var elements = mockStatic(ElementalEnchantService.class);
             var sky = mockStatic(WeatherMapVisibility.class);
             var weather = mockStatic(WeatherElementDamage.class, call ->
                     call.getMethod().getReturnType() == double.class ? 1.0 : Answers.RETURNS_DEFAULTS.answer(call))) {
            new CloseRangeDamageHandler().applyAttack(attack, player, lines.size());
            var result = receipts.get(player.getId());
            assertNotNull(result);
            if (result.damage() > 0) {
                var hits = Map.of(OID, lines.size());
                casts.verify(() -> VSkillCast.ownerAttacked(player, 0, hits));
                cores.verify(() -> VCoreEvents.attack(player, hits));
            }
            casts.verifyNoMoreInteractions();
            cores.verifyNoMoreInteractions();
            return result;
        }
    }

    private void checkFeedback(Character player, MonsterHit hit, Monster target, int remaining) {
        if (hit.damage() == 0) {
            assertEquals(MonsterHit.NONE, hit);
            verify(player, never()).sendPacket(any());
            verify(player, never()).dptOnDamage(anyInt(), anyLong());
            verify(player, never()).addBattleStatsAggroDamage(anyLong());
            verify(listener, never()).monsterDamaged(eq(player), anyInt());
            return;
        }
        verify(player).dptOnDamage(0, hit.damage());
        verify(player).addBattleStatsAggroDamage(hit.damage());
        verify(listener).monsterDamaged(player, Math.toIntExact(hit.damage()));
        var packet = ArgumentCaptor.forClass(Packet.class);
        verify(player).sendPacket(packet.capture());
        var bytes = ByteBuffer.wrap(packet.getValue().getBytes()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(SendOpcode.SHOW_MONSTER_HP.getValue(), Short.toUnsignedInt(bytes.getShort()));
        assertEquals(OID, bytes.getInt());
        // 普通怪击杀前的血条包最低显示 1%。另一名角色只应看到自己命中时的剩余血量。
        long after = hit.killed() ? 0 : remaining - hit.damage();
        assertEquals(Math.max(1L, after * 100 / target.getMaxHp()), Byte.toUnsignedInt(bytes.get()));
        assertFalse(bytes.hasRemaining());
    }

    @ParameterizedTest
    @ValueSource(ints = {5, 100})
    void simultaneousOrdinaryAttacksCreditOnlyTheirOwnDebits(int remaining) throws Exception {
        var first = attacker(17);
        var second = attacker(23);
        var mob = target(remaining);
        MonsterHit a;
        MonsterHit b;
        var pool = Executors.newFixedThreadPool(2, Thread.ofPlatform().daemon().factory());
        try {
            var left = pool.submit(() -> attack(first, List.of(22L, 38L)));
            var right = pool.submit(() -> attack(second, List.of(80L)));
            a = left.get(60, TimeUnit.SECONDS);
            b = right.get(60, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
            assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS));
        }
        assertFalse(mob.isAlive());
        assertEquals(remaining, a.damage() + b.damage());
        assertNotEquals(a.killed(), b.killed());
        // 剩 5 点时首击致死，剩 100 点时先到的一方足额，后到的一方只扣余量。
        if (remaining == 5) {
            assertEquals(a.killed() ? 5 : 0, a.damage());
            assertEquals(b.killed() ? 5 : 0, b.damage());
        } else {
            assertEquals(a.killed() ? 20 : 60, a.damage());
            assertEquals(b.killed() ? 40 : 80, b.damage());
        }
        var killer = ArgumentCaptor.forClass(Character.class);
        verify(map).killMonster(eq(mob), killer.capture(), eq(true));
        assertSame(a.killed() ? first : second, killer.getValue());
        var expected = new HashMap<Integer, Long>();
        if (a.damage() > 0) expected.put(first.getId(), a.damage());
        if (b.damage() > 0) expected.put(second.getId(), b.damage());
        assertEquals(expected, mob.getTakenDamageSnapshot());
        checkFeedback(first, a, mob, remaining);
        checkFeedback(second, b, mob, remaining);
    }
}
