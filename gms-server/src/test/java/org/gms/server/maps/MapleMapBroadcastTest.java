package org.gms.server.maps;

import org.gms.client.Client;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.Packet;
import org.junit.jupiter.api.Test;

import java.awt.Point;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicIntegerArray;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@org.junit.jupiter.api.extension.ExtendWith(org.gms.support.OfflineGameContext.class)
class MapleMapBroadcastTest {
    private static final Packet MARKER = () -> new byte[]{1};

    @Test
    void statUpdateBatchKeepsConcurrentProducersAndDefersNewCallbacks() throws Exception {
        var map = new MapleMapBroadcastFixture(2).map;
        int perWorker = 1000;
        var calls = new AtomicIntegerArray(4 * perWorker + 1);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(5)) {
            for (int worker = 0; worker < 4; worker++) {
                int first = worker * perWorker;
                pool.submit(() -> {
                    start.await();
                    for (int offset = 0; offset < perWorker; offset++) {
                        int key = first + offset;
                        map.registerCharacterStatUpdate(() -> calls.incrementAndGet(key));
                    }
                    return null;
                });
            }
            start.countDown();
            var ticking = pool.submit(() -> {
                for (int n = 0; n < 1000; n++) map.runCharacterStatUpdate();
            });
            ticking.get(10, TimeUnit.SECONDS);
        }
        int last = calls.length() - 1;
        map.registerCharacterStatUpdate(() -> map.registerCharacterStatUpdate(() -> calls.incrementAndGet(last)));
        map.runCharacterStatUpdate();
        assertEquals(0, calls.get(last));
        map.runCharacterStatUpdate();
        for (int i = 0; i < calls.length(); i++) assertEquals(1, calls.get(i));
    }

    @Test
    void movementChecksContinueWhileCharacterSaveHoldsThePlayerMonitor() throws Exception {
        var scene = new MapleMapBroadcastFixture(2);
        var actor = scene.clients[0].getPlayer();
        try (var pool = Executors.newSingleThreadExecutor()) {
            synchronized (actor) { // saveCharToDB 的事务边界
                var worker = pool.submit(() -> {
                    actor.markRegularMove(new Point(0, 40), new Point(70, 40));
                    actor.getMovementBeforePositionForDistanceCheck();
                    actor.consumeMovementDistanceCheckContext();
                    actor.markTeleportLikeMove(new Point(70, 40), new Point(650, 40));
                    actor.getTeleportBeforePositionForDistanceCheck();
                    actor.consumeTeleportDistanceCheckContext();
                    actor.clearTeleportDistanceContext();
                    assertNull(actor.getMovementBeforePositionForDistanceCheck());
                    assertNull(actor.getTeleportBeforePositionForDistanceCheck());
                });
                worker.get(3, TimeUnit.SECONDS);
            }
        }
    }

    @Test
    void largeAudienceSkipsSenderAndDisconnectWithoutReorderingMessages() throws Exception {
        var scene = new MapleMapBroadcastFixture(64);
        var source = scene.clients[9].getPlayer();
        scene.clients[46].getPlayer().setClient(null);
        try (var pool = Executors.newFixedThreadPool(4)) {
            for (int pass = 0; pass < 4; pass++) {
                Packet first = () -> new byte[]{2};
                for (var sink : scene.clients) {
                    sink.reset(false);
                    sink.beforeSend = () -> {
                        if (sink.attempts == 1) assertSame(first, sink.last);
                    };
                }
                pool.submit(() -> {
                    scene.map.broadcastMessage(source, first, false);
                    scene.map.broadcastMessage(source, MARKER, false);
                }).get(10, TimeUnit.SECONDS);
                for (int i = 0; i < scene.clients.length; i++) {
                    var sink = scene.clients[i];
                    assertEquals(i == 9 || i == 46 ? 0 : 2, sink.accepted);
                    if (sink.accepted > 0) assertSame(MARKER, sink.last);
                }
                assertEquals(63, scene.map.getCharacters().size());
            }
        }
    }

    @Test
    void realMovementPacketReachesEveryOtherCharacterUnchanged() throws Exception {
        var scene = new MapleMapBroadcastFixture(4);
        var clients = scene.clients;
        scene.move(0, -321, 81);
        assertEquals(new Point(-321, 81), clients[0].getPlayer().getPosition());
        assertEquals(0, clients[0].attempts);
        for (int i = 1; i < clients.length; i++) {
            assertEquals(1, clients[i].accepted);
            assertSame(clients[1].last, clients[i].last);
        }
        var out = ByteBuffer.wrap(clients[1].last.getBytes()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals((short) SendOpcode.MOVE_PLAYER.getValue(), out.getShort());
        assertEquals(clients[0].getPlayer().getId(), out.getInt());
        assertEquals(0, out.getInt());
        assertEquals(1, out.get());
        assertEquals(0, out.get());
        assertEquals(-321, out.getShort());
        assertEquals(81, out.getShort());
        assertEquals(0, out.getInt());
        assertEquals(0, out.getShort());
        assertEquals(2, out.get());
        assertEquals(100, out.getShort());
        assertFalse(out.hasRemaining());
    }

    @Test
    void cachedAudiencePreservesRangeBoundaryRepeatAndGmVisibility() throws Exception {
        var scene = new MapleMapBroadcastFixture(3);
        var clients = scene.clients;
        var source = clients[0].getPlayer();
        clients[1].getPlayer().setPosition(new Point(850, 0));
        clients[2].getPlayer().setPosition(new Point(851, 0));
        clients[2].getPlayer().setGMLevel(3);
        scene.map.broadcastMessage(source, MARKER, true, true);
        scene.map.broadcastGMMessage(source, MARKER, false);
        scene.map.broadcastNONGMMessage(source, MARKER, false);
        assertEquals(1, clients[0].accepted);
        assertEquals(2, clients[1].accepted);
        assertEquals(1, clients[2].accepted);
        clients[1].getPlayer().setGMLevel(4);
        scene.map.broadcastGMPacket(clients[2].getPlayer(), MARKER);
        assertEquals(3, clients[1].accepted);
        assertEquals(1, clients[2].accepted);
    }

    @Test
    void concurrentReadersSkipDisconnectedCharactersAndRetireSnapshotSafely() throws Exception {
        var scene = new MapleMapBroadcastFixture(3);
        var before = scene.map.getCharacters();
        assertThrows(UnsupportedOperationException.class, before::clear);
        scene.clients[1].getPlayer().setClient(null);
        CountDownLatch readers = new CountDownLatch(2);
        scene.clients[0].beforeSend = () -> {
            readers.countDown();
            try {
                assertTrue(readers.await(5, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> scene.map.broadcastMessage(MARKER));
            var b = pool.submit(() -> scene.map.broadcastMessage(MARKER));
            a.get(10, TimeUnit.SECONDS);
            b.get(10, TimeUnit.SECONDS);
        }
        assertEquals(3, before.size());
        assertEquals(2, scene.map.getCharacters().size());
        assertEquals(2, scene.clients[0].accepted);
        assertEquals(0, scene.clients[1].attempts);
        assertEquals(2, scene.clients[2].accepted);
    }

    @Test
    void bossHpBroadcastSkipsDisconnectedClientAndStillHonorsDistance() throws Exception {
        var scene = new MapleMapBroadcastFixture(3);
        var before = scene.map.getCharacters();
        Client near = mock(Client.class);
        Client far = mock(Client.class);
        scene.clients[0].getPlayer().setClient(null);
        scene.clients[1].getPlayer().setClient(near);
        scene.clients[1].getPlayer().setPosition(new Point(850, 0));
        scene.clients[2].getPlayer().setClient(far);
        scene.clients[2].getPlayer().setPosition(new Point(851, 0));
        scene.map.broadcastBossHpMessage(null, 42, MARKER, new Point(0, 0));
        verify(near).announceBossHpBar(null, 42, MARKER);
        verifyNoInteractions(far);
        assertEquals(3, before.size());
        assertEquals(2, scene.map.getCharacters().size());
        scene.map.broadcastBossHpMessage(null, 43, MARKER);
        verify(near).announceBossHpBar(null, 43, MARKER);
        verify(far).announceBossHpBar(null, 43, MARKER);
    }

    @Test
    void visibilityTracksDynamicObjectIdentityAndRangeWithoutScanningPlayers() throws Exception {
        var scene = new MapleMapBroadcastFixture(2);
        var player = scene.clients[0].getPlayer();
        var object = new ProbeObject();
        object.setPosition(new Point(851, 0));
        scene.map.addMapObject(object);
        scene.move(0, 0, 0);
        assertEquals(0, object.spawned);
        scene.move(0, 1, 0);
        scene.move(0, 2, 0);
        assertEquals(1, object.spawned);
        assertTrue(player.isMapObjectVisible(object));
        scene.move(0, 0, 0);
        assertEquals(1, object.destroyed);
        scene.move(0, 1, 0);
        assertEquals(2, object.spawned);
        scene.map.removeMapObject(object);
        scene.move(0, 2, 0);
        assertFalse(player.isMapObjectVisible(object));
        assertEquals(2, object.spawned);
        assertEquals(2, scene.map.getAllPlayers().size());
    }

    private static final class ProbeObject extends AbstractMapObject {
        int spawned, destroyed;
        @Override public MapObjectType getType() { return MapObjectType.ITEM; }
        @Override public void sendSpawnData(Client client) { spawned++; }
        @Override public void sendDestroyData(Client client) { destroyed++; }
    }
}
