package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.combat.element.ElementalConfig;
import org.gms.combat.element.ElementalEnchantService;
import org.gms.combat.element.ElementalSnapshot;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.Packet;
import org.gms.server.life.Element;
import org.gms.server.life.ElementalEffectiveness;
import org.gms.server.life.Monster;
import org.gms.server.life.MonsterStats;
import org.gms.server.maps.MapleMap;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.gms.net.server.channel.handlers.AbstractDealDamageHandler.applyElementalBonusDamage;
import static org.gms.net.server.channel.handlers.AbstractDealDamageHandler.settle;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class ElementalRaceSettlementTest {
    private final MapleMap map = mock(MapleMap.class);
    private final Character first = player(1);
    private final Character second = player(2);
    private final AtomicInteger deaths = new AtomicInteger();
    private Character killer;
    private Map<Integer, Long> atKill;

    private Character player(int id) {
        Character owner = mock(Character.class);
        when(owner.getId()).thenReturn(id);
        when(owner.getDamageSkin()).thenReturn(10 + id);
        when(owner.getMap()).thenReturn(map);
        when(owner.computeEffectiveDamageCap()).thenReturn(10_000L);
        return owner;
    }

    private Monster target(int hp) {
        MonsterStats stats = new MonsterStats();
        stats.setHp(hp);
        Monster mob = new Monster(100100, stats) {
            @Override public void broadcastMobHpBar(Character owner) {}
        };
        mob.getStats().setEffectiveness(Element.FIRE, ElementalEffectiveness.WEAK);
        mob.setMap(map);
        mob.setObjectId(901);
        when(map.getMonsterByOid(901)).thenReturn(mob);
        doCallRealMethod().when(map).hitMonster(any(), eq(mob), anyLong());
        doCallRealMethod().when(map).hitMonster(any(), eq(mob), anyLong(), anyBoolean());
        doAnswer(call -> {
            assertEquals(0, mob.getHp());
            atKill = mob.getTakenDamageSnapshot();
            killer = call.getArgument(1);
            deaths.incrementAndGet();
            mob.disposeMapObject();
            return null;
        }).when(map).killMonster(eq(mob), any(), eq(true));
        return mob;
    }

    private long bonus(Character owner, Monster mob, long main) {
        // Mockito 静态替身只对当前线程生效。每名攻击者各自使用真实的火弱点追伤公式。
        var defaults = ElementalConfig.defaults();
        var service = mock(ElementalEnchantService.class);
        when(service.getSnapshot(owner)).thenReturn(ElementalSnapshot.builder().activeElem((byte) 1).build());
        try (var providers = mockStatic(ElementalEnchantService.class);
             var config = mockStatic(ElementalConfig.class)) {
            config.when(ElementalConfig::load).thenReturn(defaults);
            providers.when(ElementalEnchantService::getInstance).thenReturn(service);
            return applyElementalBonusDamage(owner, mob, map, 10, Element.FIRE, main);
        }
    }

    private record Receipts(long first, long second) {}

    private Receipts race(Monster mob, Callable<Long> a, Callable<Long> b) throws Exception {
        // 两端已通过存活校验，再进入真实地图及怪物扣血路径。主段和追伤各复用一轮屏障。
        var ready = new CyclicBarrier(2);
        doAnswer(call -> {
            ready.await(30, TimeUnit.SECONDS);
            return call.callRealMethod();
        }).when(map).hitMonster(any(), eq(mob), anyLong());
        doAnswer(call -> {
            ready.await(30, TimeUnit.SECONDS);
            return call.callRealMethod();
        }).when(map).hitMonsterWithFeedback(any(), eq(mob), anyLong(), any());
        try (var pool = Executors.newFixedThreadPool(2)) {
            var left = pool.submit(a);
            var right = pool.submit(b);
            return new Receipts(left.get(60, TimeUnit.SECONDS), right.get(60, TimeUnit.SECONDS));
        }
    }

    private void checkKill(Monster mob, Character last, long a, long b) {
        assertFalse(mob.isAlive());
        assertEquals(mob.getMaxHp(), a + b);
        assertSame(last, killer);
        assertEquals(Map.of(1, a, 2, b), atKill);
        assertEquals(0, settle(first, map, mob, 150));
        assertEquals(0, bonus(second, mob, 150));
        assertEquals(atKill, mob.getTakenDamageSnapshot());
        assertEquals(1, deaths.get());
    }

    private void checkBroadcasts(Monster mob, long a, long b) {
        var expected = new HashMap<Integer, Long>();
        if (a > 0) expected.put(first.getId(), a);
        if (b > 0) expected.put(second.getId(), b);
        var sent = ArgumentCaptor.forClass(Packet.class);
        verify(map, times(expected.size())).broadcastMessage(sent.capture());
        // 解读实际发送的包。两条线程的广播顺序不确定，按攻击者比对，实扣为零时不得发包。
        var actual = new HashMap<Integer, Long>();
        for (var packet : sent.getAllValues()) {
            var bytes = ByteBuffer.wrap(packet.getBytes()).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals(SendOpcode.ELEMENT_BONUS_DAMAGE.getValue(), Short.toUnsignedInt(bytes.getShort()));
            int attacker = bytes.getInt();
            assertEquals(mob.getObjectId(), bytes.getInt());
            assertEquals(1, bytes.get()); // 火
            bytes.get(); // 克制标签
            assertNull(actual.put(attacker, bytes.getLong()), "同一角色的追伤重复广播");
            assertEquals(1, bytes.get()); // 同源
            assertEquals(0x32315958, bytes.getInt());
            assertEquals(10 + attacker, bytes.getInt());
            assertFalse(bytes.hasRemaining());
        }
        assertEquals(expected, actual);
    }

    @ParameterizedTest
    @ValueSource(ints = {5, 31})
    void twoMainHitsAndTheirBonusesShareOneLife(int remaining) throws Exception {
        var mob = target(300 + remaining);
        var hits = race(mob, () -> mainThenBonus(first, mob), () -> mainThenBonus(second, mob));
        // 两段主伤各 150，理论追伤各 26。剩 5 时后到者为零，剩 31 时先到者足额。
        assertEquals(remaining, hits.first() + hits.second());
        assertTrue(hits.first() == 5 || hits.second() == 5);
        checkKill(mob, hits.first() == 5 ? first : second, 150 + hits.first(), 150 + hits.second());
        checkBroadcasts(mob, hits.first(), hits.second());
    }

    @Test void killingNumberPrecedesRemovalAndThrownFeedbackCannotCancelDeath() {
        var mob = target(5);
        doCallRealMethod().when(map).hitMonsterWithFeedback(any(), eq(mob), anyLong(), any());
        var seen = new AtomicInteger();
        var receipt = map.hitMonsterWithFeedback(first, mob, 26, amount -> {
            assertEquals(0, deaths.get());
            seen.set(Math.toIntExact(amount));
            throw new IllegalStateException("test: disconnected receiver");
        });
        assertEquals(5, seen.get());
        assertEquals(5, receipt.damage());
        assertTrue(receipt.killed());
        assertEquals(1, deaths.get());
        assertSame(first, killer);
    }

    private long mainThenBonus(Character owner, Monster mob) {
        long main = settle(owner, map, mob, 150);
        assertEquals(150, main);
        return bonus(owner, mob, main);
    }

    @Test void ordinaryHitCanRaceAnotherPlayersElementalFinisher() throws Exception {
        var mob = target(180);
        long main = settle(first, map, mob, 150);
        assertEquals(150, main);
        var hits = race(mob, () -> bonus(first, mob, main), () -> settle(second, map, mob, 10));
        // 剩 30，先到的追伤拿 26、普通攻击补 4，或普通攻击先拿 10、追伤补 20。
        assertTrue(hits.equals(new Receipts(26, 4)) || hits.equals(new Receipts(20, 10)));
        checkKill(mob, hits.first() == 20 ? first : second, main + hits.first(), hits.second());
        checkBroadcasts(mob, hits.first(), 0);
    }
}
