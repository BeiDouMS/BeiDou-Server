package org.gms.server.maps;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.constants.skills.Beginner;
import org.gms.net.packet.Packet;
import org.gms.net.server.channel.Channel;
import org.gms.support.OfflineGameContext;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 真实地图、角色与离场流程。跳过场景脚本和外部服务，只给每个收件人记录可见性消息。 */
@ExtendWith(OfflineGameContext.class)
@Timeout(45)
class FieldVisitTest {
    private static final int JOIN = 1, PRESENT = 2, REMOVE = 3, HIDDEN = 4, SELF = 5, CHAIR = 6;

    private record Event(int kind, int actor) {
        Packet packet() { return () -> new byte[]{(byte) kind, (byte) actor}; }
    }

    private static final class Receiver extends Client {
        final Character player;
        final List<Event> events = new CopyOnWriteArrayList<>();

        Receiver(Character player) {
            super(Type.CHANNEL, player.getId(), "127.0.0.1", null, 0, 1);
            this.player = player;
            player.setClient(this);
        }

        @Override public Character getPlayer() { return player; }
        @Override public Channel getChannelServer() { return null; }
        @Override public boolean isSessionActive() { return true; }
        @Override public void sendPacket(Packet packet) {
            byte[] data = packet.getBytes();
            assertEquals(2, data.length);
            events.add(new Event(data[0], data[1]));
        }

        List<Integer> from(int id) {
            return events.stream().filter(event -> event.actor == id).map(Event::kind).toList();
        }
    }

    // 每次构包均在发起线程上模拟，不能让 Mockito 的线程局部设置跨到另一个访问者。
    private static MockedStatic<PacketCreator> packets(Runnable beforeSpawn) {
        var scope = mockStatic(PacketCreator.class);
        scope.when(() -> PacketCreator.spawnPlayerWithPetGear(any(), any(), anyBoolean())).thenAnswer(call -> {
            if (beforeSpawn != null) beforeSpawn.run();
            Character player = call.getArgument(1);
            boolean entering = call.getArgument(2);
            return List.of(new Event(entering ? JOIN : PRESENT, player.getId()).packet());
        });
        scope.when(() -> PacketCreator.removePlayerFromMap(anyInt()))
                .thenAnswer(call -> new Event(REMOVE, call.getArgument(0)).packet());
        scope.when(() -> PacketCreator.giveForeignChairSkillEffect(anyInt()))
                .thenAnswer(call -> new Event(CHAIR, call.getArgument(0)).packet());
        scope.when(() -> PacketCreator.giveForeignBuff(anyInt(), anyList()))
                .thenAnswer(call -> new Event(HIDDEN, call.getArgument(0)).packet());
        scope.when(() -> PacketCreator.getGMEffect(0x10, (byte) 1)).thenReturn(new Event(SELF, 0).packet());
        return scope;
    }

    private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        Field f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static final class Scene {
        final MapleMap map;
        final Receiver[] receivers;
        final Object[] tickets;
        final Class<?> visitType;
        final Method publish;
        final Method placement;

        Scene(int count) throws ReflectiveOperationException {
            var fixture = new MapleMapBroadcastFixture(count);
            map = fixture.map;
            visitType = Class.forName(MapleMap.class.getName() + "$FieldVisit");
            publish = MapleMap.class.getDeclaredMethod("publishVisit", visitType);
            placement = MapleMap.class.getDeclaredMethod("sendObjectPlacement", Client.class);
            publish.setAccessible(true);
            placement.setAccessible(true);
            receivers = new Receiver[count];
            tickets = new Object[count];
            // 旧夹具已填角色集合和地图物件。还原到入图脚本执行完、尚未发布角色的状态。
            ((Map<?, ?>) field(MapleMap.class, "mapobjects").get(map)).clear();
            for (int i = 0; i < count; i++) {
                Character player = fixture.clients[i].getPlayer();
                ((AtomicBoolean) field(Character.class, "awayFromWorld").get(player)).set(false);
                receivers[i] = new Receiver(player);
                tickets[i] = register(player);
            }
        }

        // 只在尚未启动并发任务或旧一轮已经退出的情况下预登记。
        @SuppressWarnings("unchecked")
        Object register(Character player) throws ReflectiveOperationException {
            var constructor = visitType.getDeclaredConstructor(MapleMap.class, Character.class);
            constructor.setAccessible(true);
            Object visit = constructor.newInstance(map, player);
            ((Collection<Character>) field(MapleMap.class, "characters").get(map)).add(player);
            field(MapleMap.class, "recipients").set(map, null);
            var visits = (Map<Character, Object>) field(MapleMap.class, "visits").get(map);
            assertNull(visits.put(player, visit));
            return visit;
        }

        boolean enter(int index) throws ReflectiveOperationException {
            if (!(boolean) publish.invoke(map, tickets[index])) return false;
            placement.invoke(map, receivers[index]);
            return true;
        }
    }

    @Test void gearOnlyFollowsPublishedOwnersAndNeverCrossesALeave() throws Exception {
        var scene = new Scene(3);
        var owner = scene.receivers[0].getPlayer();
        var gear = new Event(7, owner.getId()).packet();
        try (var scope = packets(null)) {
            assertTrue(scene.enter(0));
            assertTrue(scene.enter(1));
            scene.map.broadcastPetUpdate(owner, List.of(gear));
            assertEquals(List.of(7), scene.receivers[0].from(owner.getId()));
            assertEquals(List.of(PRESENT, 7), scene.receivers[1].from(owner.getId()));
            assertTrue(scene.receivers[2].from(owner.getId()).isEmpty());
            assertTrue(scene.enter(2));
            scene.map.beginFieldTransfer(scene.receivers[1].getPlayer());
            scene.map.broadcastPetUpdate(owner, List.of(gear));
            assertEquals(List.of(PRESENT, 7), scene.receivers[1].from(owner.getId()));
            assertEquals(List.of(PRESENT, 7), scene.receivers[2].from(owner.getId()));
            scene.map.beginFieldTransfer(owner);
            scene.map.broadcastPetUpdate(owner, List.of(gear));
            assertEquals(List.of(PRESENT, 7), scene.receivers[2].from(owner.getId()));
        }
    }

    @Test void gearChangedDuringSpawnIsResampledInsteadOfSentBeforeThePlayer() throws Exception {
        var scene = new Scene(2);
        var owner = scene.receivers[0].getPlayer();
        var gear = new Event(7, owner.getId()).packet();
        AtomicBoolean changed = new AtomicBoolean();
        try (var scope = packets(() -> {
            if (changed.compareAndSet(false, true)) scene.map.broadcastPetUpdate(owner, List.of(gear));
        })) {
            assertTrue(scene.enter(0));
            assertTrue(scene.enter(1));
            assertTrue(changed.get());
            assertEquals(List.of(7), scene.receivers[0].from(owner.getId()));
            assertEquals(List.of(PRESENT), scene.receivers[1].from(owner.getId()));
            scope.verify(() -> PacketCreator.spawnPlayerWithPetGear(any(), eq(owner), eq(false)), times(2));
        }
    }

    @Test void revealResamplesGearBeforeReleasingUpdatesToTheObserver() throws Exception {
        var scene = new Scene(2);
        var owner = scene.receivers[0].getPlayer();
        owner.setGMLevel(2);
        field(Character.class, "hidden").setBoolean(owner, true);
        var gear = new Event(7, owner.getId()).packet();
        try (var ignored = packets(null)) {
            assertTrue(scene.enter(0));
            assertTrue(scene.enter(1));
            scene.map.broadcastPetUpdate(owner, List.of(gear));
            assertTrue(scene.receivers[1].from(owner.getId()).isEmpty());
        }
        scene.map.beginPetReveal(owner);
        field(Character.class, "hidden").setBoolean(owner, false);
        AtomicBoolean changed = new AtomicBoolean();
        try (var scope = packets(() -> {
            if (changed.compareAndSet(false, true)) scene.map.broadcastPetUpdate(owner, List.of(gear));
        })) {
            scene.map.broadcastSpawnPlayerMapObjectMessage(owner, owner, false);
            scope.verify(() -> PacketCreator.spawnPlayerWithPetGear(any(), eq(owner), eq(false)), times(2));
            scene.map.broadcastPetUpdate(owner, List.of(gear));
            assertEquals(List.of(PRESENT, 7), scene.receivers[1].from(owner.getId()));
        }
    }

    @Test void simultaneousPublicationsProduceExactlyOneSpawnInEachDirection() throws Exception {
        var scene = new Scene(4);
        var ready = new CountDownLatch(scene.receivers.length);
        var go = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(scene.receivers.length, Thread.ofPlatform().daemon().factory());
        var tasks = new ArrayList<Future<Boolean>>();
        try {
            for (int n = 0; n < scene.receivers.length; n++) {
                int index = n;
                tasks.add(pool.submit(() -> {
                    try (var ignored = packets(null)) {
                        ready.countDown();
                        assertTrue(go.await(10, TimeUnit.SECONDS));
                        return scene.enter(index);
                    }
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            go.countDown();
            for (var task : tasks) assertTrue(task.get(10, TimeUnit.SECONDS));
        } finally {
            go.countDown();
            pool.shutdownNow();
        }
        for (var viewer : scene.receivers) {
            assertEquals(scene.receivers.length - 1, viewer.events.size());
            assertTrue(viewer.from(viewer.player.getId()).isEmpty());
            for (var other : scene.receivers) {
                if (viewer == other) continue;
                var forward = viewer.from(other.player.getId());
                assertEquals(1, forward.size());
                assertEquals(List.of(forward.getFirst() == JOIN ? PRESENT : JOIN), other.from(viewer.player.getId()));
            }
        }
    }

    @SuppressWarnings("unchecked")
    @Test void hiddenVisitorIsSentOnlyToEachGmAndIsNotRebroadcastOnAnotherArrival() throws Exception {
        var scene = new Scene(4);
        var clients = scene.receivers;
        for (int id : new int[]{0, 1, 3}) clients[id].player.setGMLevel(2);
        field(Character.class, "hidden").setBoolean(clients[1].player, true);
        var effects = (Map<Integer, Map<?, ?>>) field(Character.class, "buffEffects").get(clients[1].player);
        effects.put(Beginner.MAP_CHAIR, Map.of());
        try (var ignored = packets(null)) {
            for (int i = 0; i < clients.length; i++) assertTrue(scene.enter(i));
        }
        assertEquals(List.of(JOIN, HIDDEN), clients[0].from(2));
        assertEquals(List.of(SELF), clients[1].from(0));
        assertTrue(clients[2].from(2).isEmpty());
        assertEquals(List.of(PRESENT, CHAIR, HIDDEN), clients[3].from(2));
        assertEquals(List.of(JOIN), clients[1].from(3));
    }

    @Test void retiredTicketCannotPublishOnReturnAndScriptWarpCancelsPublication() throws Exception {
        var scene = new Scene(3);
        var viewer = scene.receivers[0];
        Character returning = scene.receivers[1].player;
        try (var ignored = packets(null)) {
            assertTrue(scene.enter(0));
            assertTrue(scene.enter(1));
            scene.map.removePlayer(returning);
            assertNull(scene.map.getMapObject(returning.getId()));
            var old = scene.tickets[1];
            scene.tickets[1] = scene.register(returning);
            assertTrue(scene.enter(1));
            assertFalse((boolean) scene.publish.invoke(scene.map, old));
            assertSame(returning, scene.map.getMapObject(returning.getId()));
            scene.receivers[2].player.setMap(new MapleMapBroadcastFixture(0).map);
            assertFalse(scene.enter(2));
        }
        assertEquals(List.of(JOIN, REMOVE, JOIN), viewer.from(2));
        assertTrue(viewer.from(3).isEmpty());
    }

    @Test void sameMapTransferStopsSpawnsBeforeThePlayerObjectIsRemoved() throws Exception {
        var scene = new Scene(3);
        var transferring = scene.receivers[1].player;
        try (var ignored = packets(null)) {
            assertTrue(scene.enter(0));
            assertTrue(scene.enter(1));
            scene.map.beginFieldTransfer(transferring);
            assertSame(transferring, scene.map.getMapObject(transferring.getId()));
            assertTrue(scene.enter(2));
            assertTrue(scene.receivers[1].from(3).isEmpty());
            assertTrue(scene.receivers[2].from(2).isEmpty());
            scene.map.removePlayer(transferring);
            assertEquals(List.of(JOIN, REMOVE), scene.receivers[0].from(2));
        }
    }

    @Test void delayedOldDisconnectCannotEraseAReplacementWithTheSameId() throws Exception {
        var scene = new Scene(2);
        var previous = scene.receivers[1].player;
        var replacement = new Scene(2).receivers[1];
        try (var ignored = packets(null)) {
            assertTrue(scene.enter(0));
            assertTrue(scene.enter(1));
            scene.map.removePlayer(previous);
            replacement.player.setMap(scene.map);
            scene.receivers[1] = replacement;
            scene.tickets[1] = scene.register(replacement.player);
            assertTrue(scene.enter(1));
            scene.map.removePlayer(previous);
            assertSame(replacement.player, scene.map.getMapObject(previous.getId()));
            assertEquals(List.of(JOIN, REMOVE, JOIN), scene.receivers[0].from(previous.getId()));
            assertTrue(replacement.from(previous.getId()).isEmpty());
        }
    }

    @Test void leaveDuringSpawnEncodingCannotLeaveAGhostBehind() throws Exception {
        leaveDuringEncoding(1);
    }

    @Test void viewerLeavingDuringEncodingCannotReceiveALateSpawn() throws Exception {
        leaveDuringEncoding(0);
    }

    private static void leaveDuringEncoding(int leaving) throws Exception {
        var scene = new Scene(2);
        var encoding = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        var pool = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().factory());
        try (var ignored = packets(null)) {
            assertTrue(scene.enter(0));
            var arrival = pool.submit(() -> {
                try (var worker = packets(() -> {
                    encoding.countDown();
                    try {
                        assertTrue(resume.await(10, TimeUnit.SECONDS));
                    } catch (InterruptedException interrupted) {
                        throw new AssertionError(interrupted);
                    }
                })) {
                    return scene.enter(1);
                }
            });
            assertTrue(encoding.await(10, TimeUnit.SECONDS));
            scene.map.removePlayer(scene.receivers[leaving].player);
            resume.countDown();
            assertEquals(leaving == 0, arrival.get(10, TimeUnit.SECONDS));
            int remaining = 1 - leaving;
            assertNull(scene.map.getMapObject(leaving + 1));
            assertEquals(List.of(REMOVE), scene.receivers[remaining].from(leaving + 1));
            assertTrue(scene.receivers[leaving].from(remaining + 1).isEmpty());
        } finally {
            resume.countDown();
            pool.shutdownNow();
        }
    }
}
