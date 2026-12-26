package org.gms.server.life;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.Packet;
import org.gms.net.server.coordinator.world.MonsterAggroCoordinator;
import org.gms.net.server.world.World;
import org.gms.server.maps.MapleMap;
import org.gms.support.OfflineGameContext;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.awt.Point;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class BossGaugeOidTest {
    private static final int TEMPLATE = 8910100;
    private static final long LARGE = 9_381_000_111L;
    private static final long NORMAL = 2_100_000_000L;

    @Test void onlyPositiveObjectIdsExtendTheLegacyPrefixAndHp64RemainsLast() {
        for (long max : new long[]{NORMAL, Integer.MAX_VALUE, 2_147_483_648L, LARGE, Long.MAX_VALUE}) {
            for (long requested : new long[]{-1, 0, 1, max / 2, max - 1, max, Long.MAX_VALUE}) {
                long current = Math.clamp(requested, 0L, max);
                byte[] original = PacketCreator.showBossHP(TEMPLATE, requested, max, (byte) 1, (byte) 5).getBytes();
                boolean wide = max > Integer.MAX_VALUE;
                assertEquals(wide ? 37 : 17, original.length);
                for (int oid : new int[]{-1, 0, 1, 1_000_000_123, 2_146_999_999}) {
                    var bytes = PacketCreator.showBossHP(TEMPLATE, requested, max, (byte) 1, (byte) 5, oid).getBytes();
                    if (oid <= 0) {
                        assertArrayEquals(original, bytes);
                        continue;
                    }
                    assertEquals(wide ? 45 : 25, bytes.length);
                    assertArrayEquals(Arrays.copyOf(original, 17), Arrays.copyOf(bytes, 17));
                    var b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
                    assertEquals(0x3144494F, b.getInt(17));
                    assertEquals(oid, b.getInt(21));
                    if (wide) {
                        assertArrayEquals(Arrays.copyOfRange(original, 17, 37), Arrays.copyOfRange(bytes, 25, 45));
                        assertEquals(0x34365048, b.getInt(25));
                        assertEquals(current, b.getLong(29));
                        assertEquals(max, b.getLong(37));
                    } else {
                        assertEquals(current, b.getInt(7));
                        assertEquals(max, b.getInt(11));
                    }
                }
            }
        }
    }

    private static MapleMap field() {
        // 仇恨调度器在构造时直接访问常驻服务。此处只测试实际地图的对象分配和广播。
        try (var ignored = mockConstruction(MonsterAggroCoordinator.class)) {
            return new MapleMap(105200111, 0, 1, 100000000, 1f);
        }
    }

    private static Monster boss(MapleMap map, long hp) {
        var stats = new MonsterStats();
        stats.setHp(hp);
        stats.setBoss(true);
        stats.setTagColor(1);
        stats.setTagBgColor(5);
        var mob = spy(new Monster(TEMPLATE, stats));
        mob.setMap(map);
        mob.setPosition(new Point(489, 454));
        map.addMapObject(mob);
        doNothing().when(mob).dispatchMonsterKilled(false);
        doNothing().when(mob).aggroSwitchController(null, false);
        return mob;
    }

    private static class Viewer {
        final Character player = mock(Character.class);
        final Client client = spy(Client.createChannelClient(1L, "local", null, 0, 1));
        final Map<Integer, Long> bars = new HashMap<>();
        final List<Integer> seen = new ArrayList<>();

        Viewer(MapleMap map, Monster focus) {
            var world = mock(World.class);
            when(world.registerDisabledServerMessage(anyInt())).thenReturn(true);
            when(player.getClient()).thenReturn(client);
            when(player.getMap()).thenReturn(map);
            when(player.getPosition()).thenReturn(new Point(490, 455));
            when(player.getTargetHpBarHash()).thenReturn(focus.hashCode());
            when(player.getTargetHpBarTime()).thenAnswer(call -> System.currentTimeMillis());
            client.setPlayer(player);
            doReturn(world).when(client).getWorldServer();
            doAnswer(call -> {
                Packet wire = call.getArgument(0);
                var b = ByteBuffer.wrap(wire.getBytes()).order(ByteOrder.LITTLE_ENDIAN);
                if (b.getShort() == SendOpcode.FIELD_EFFECT.getValue() && b.get() == 5) {
                    assertEquals(TEMPLATE, b.getInt());
                    assertEquals(0x3144494F, b.getInt(17));
                    int oid = b.getInt(21);
                    long hp = b.limit() == 45 ? b.getLong(29) : b.getInt(7);
                    if (hp == 0) bars.remove(oid);
                    else bars.put(oid, hp);
                    seen.add(oid);
                }
                return null;
            }).when(client).sendPacket(any());
            doAnswer(call -> {
                client.sendPacket(call.getArgument(0));
                return null;
            }).when(player).sendPacket(any());
        }
    }

    @Test void twoObserversRetainSeparateGaugesWithinTargetCooldownAndAfterDespawn() throws Exception {
        var map = field();
        var a = boss(map, NORMAL);
        var b = boss(map, LARGE);
        int idA = a.getObjectId(), idB = b.getObjectId();
        assertNotEquals(idA, idB);
        var first = new Viewer(map, a);
        var second = new Viewer(map, b);
        // 不依赖联网登录、频道或数据库，仅为地图广播安装两个观察者。
        var recipients = MapleMap.class.getDeclaredField("recipients");
        recipients.setAccessible(true);
        recipients.set(map, new Character[]{first.player, second.player});
        a.sendSpawnData(first.client);
        b.sendSpawnData(first.client);
        b.sendSpawnData(second.client);
        a.sendSpawnData(second.client);
        assertEquals(Map.of(idA, NORMAL, idB, LARGE), first.bars);
        assertEquals(first.bars, second.bars);
        verify(first.player, never()).setTargetHpBarHash(anyInt());
        verify(second.player, never()).setTargetHpBarHash(anyInt());

        b.addHp(-3_000_000_000L);
        b.broadcastMobHpBar(second.player);
        a.addHp(-700_000_000);
        a.broadcastMobHpBar(first.player);
        var both = Map.of(idA, NORMAL - 700_000_000L, idB, LARGE - 3_000_000_000L);
        assertEquals(both, first.bars);
        assertEquals(both, second.bars);

        var beforeDeparture = b.makeBossHPBarPacket();
        b.sendDestroyData(first.client);
        first.client.announceBossHpBar(b, b.hashCode(), beforeDeparture);
        assertEquals(Map.of(idA, a.getHp()), first.bars);
        assertEquals(both, second.bars);
        // 离开期间受伤，重入后再重放离开前的高血包，主目标和同模板冷却分支都不能回滚。
        b.addHp(-1_000_000_000L);
        b.sendSpawnData(first.client);
        var afterReturn = Map.of(idA, a.getHp(), idB, LARGE - 4_000_000_000L);
        assertEquals(afterReturn, first.bars);
        map.broadcastBossHpMessage(b, b.hashCode(), beforeDeparture);
        assertEquals(afterReturn, first.bars);
        assertEquals(afterReturn, second.bars);

        // 变身或脚本清退一只，另一个同模板实例依然可见。
        map.killMonster(a, null, false);
        assertEquals(Map.of(idB, b.getHp()), first.bars);
        assertEquals(first.bars, second.bars);
        assertEquals(idA, first.seen.getLast());
        assertEquals(idA, second.seen.getLast());
        map.removeMapObject(b);
        assertTrue(b.isAlive());
        assertTrue(first.bars.isEmpty());
        assertTrue(second.bars.isEmpty());
        map.broadcastBossHpMessage(b, b.hashCode(), beforeDeparture);
        assertTrue(first.bars.isEmpty());
        assertTrue(second.bars.isEmpty());
        assertEquals(idB, first.seen.getLast());
        assertEquals(idB, second.seen.getLast());
    }

    @Test void queuedBroadcastUsesLiveDamageAndDoesNotUndoHealing() throws Exception {
        for (long max : new long[]{NORMAL, LARGE}) {
            var map = field();
            var boss = boss(map, max);
            var viewer = new Viewer(map, boss);
            boss.sendSpawnData(viewer.client);
            var ready = new CountDownLatch(1);
            try (var worker = Executors.newSingleThreadExecutor()) {
                Future<?> queued;
                synchronized (viewer.client) {
                    queued = worker.submit(() -> {
                        Packet beforeDamage = boss.makeBossHPBarPacket();
                        ready.countDown();
                        viewer.client.announceBossHpBar(boss, boss.hashCode(), beforeDamage);
                    });
                    assertTrue(ready.await(5, TimeUnit.SECONDS));
                    boss.addHp(-1000L);
                }
                queued.get(5, TimeUnit.SECONDS);
            }
            assertEquals(Map.of(boss.getObjectId(), max - 1000L), viewer.bars);
            Packet low = boss.makeBossHPBarPacket();
            assertSame(low, boss.makeBossHPBarPacket());
            boss.addHp(400L);
            viewer.client.announceBossHpBar(boss, boss.hashCode(), low);
            assertEquals(Map.of(boss.getObjectId(), max - 600L), viewer.bars);
        }
    }

    @Test void positiveSnapshotCapturedBeforeDisposeCannotReopenClearedGauge() {
        for (long max : new long[]{NORMAL, LARGE}) {
            var map = field();
            var boss = boss(map, max);
            var viewer = new Viewer(map, boss);
            Packet beforeDeath = boss.makeBossHPBarPacket();
            viewer.client.announceBossHpBar(boss, boss.hashCode(), beforeDeath);
            assertEquals(Map.of(boss.getObjectId(), max), viewer.bars);
            boss.disposeMapObject();
            viewer.client.announceBossHpBar(boss, boss.hashCode(), boss.makeBossHPClearPacket());
            assertTrue(viewer.bars.isEmpty());
            viewer.client.announceBossHpBar(boss, boss.hashCode(), beforeDeath);
            assertTrue(viewer.bars.isEmpty());
            assertEquals(3, viewer.seen.size());
            verify(viewer.player, times(1)).setTargetHpBarTime(anyLong());
        }
    }

    @Test void latePacketCannotReopenBarOnAnotherFieldUsingTheSameOid() {
        var old = field();
        var next = field();
        var a = boss(old, NORMAL);
        var b = boss(next, LARGE);
        assertEquals(a.getObjectId(), b.getObjectId());
        var viewer = new Viewer(next, b);
        b.sendSpawnData(viewer.client);
        a.sendSpawnData(viewer.client);
        a.sendDestroyData(viewer.client);
        viewer.client.announceBossHpBar(a, a.hashCode(), a.makeBossHPBarPacket());
        a.disposeMapObject();
        viewer.client.announceBossHpBar(a, a.hashCode(), a.makeBossHPClearPacket());
        assertEquals(Map.of(b.getObjectId(), LARGE), viewer.bars);
        assertEquals(1, viewer.seen.size());
    }
}
