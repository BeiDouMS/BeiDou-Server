package org.gms.server.maps;

import org.gms.net.opcodes.SendOpcode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(30)
class ScratchLoginPeerTest {
    private static ByteBuffer packet(SendOpcode opcode, int bytes) {
        return ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN).putShort((short) opcode.getValue());
    }

    private static byte[] field(int id) {
        // PacketCreator.getCharInfo / addCharacterInfo / addCharStats 的身份前缀。
        return packet(SendOpcode.SET_FIELD, 35).putInt(0).put((byte) 1).put((byte) 1).putShort((short) 0)
                .putInt(123).putInt(456).putInt(789).putLong(-1).put((byte) 0).putInt(id).array();
    }

    private static byte[] spawn(int id) {
        return packet(SendOpcode.SPAWN_PLAYER, 6).putInt(id).array();
    }

    private static byte[] barrier() {
        return packet(SendOpcode.CLIENT_CONFIG, 2).array();
    }

    @Test void orderIndependentDistinctPeersAndAncillaryFramesStopAtTheChannelBarrier() throws Exception {
        var entry = new ScratchLoginPeer.Field(2, 4);
        entry.accept(field(2));
        assertTrue(entry.entered());
        assertFalse(entry.complete());
        entry.accept(packet(SendOpcode.STAT_CHANGED, 8).array());
        entry.accept(spawn(4));
        entry.accept(spawn(1));
        entry.accept(spawn(3));
        assertFalse(entry.complete());
        entry.accept(barrier());
        assertTrue(entry.complete());
        assertEquals(3, entry.uniqueSpawns());
        assertEquals(3, entry.spawns());
        assertEquals(6, entry.frames());
        assertThrows(IOException.class, () -> entry.accept(barrier()));
    }

    @Test void rejectsWrongActorWarpTruncationAndUnexpectedCombat() throws Exception {
        var entry = new ScratchLoginPeer.Field(1, 3);
        assertThrows(IOException.class, () -> entry.accept(field(2)));
        assertThrows(IOException.class, () -> entry.accept(new byte[1]));
        assertThrows(IOException.class, () -> entry.accept(packet(SendOpcode.SET_FIELD, 34).array()));
        byte[] warp = field(1);
        warp[6] = 0;
        assertThrows(IOException.class, () -> entry.accept(warp));
        assertFalse(entry.entered());
        entry.accept(field(1));
        assertThrows(IOException.class, () -> entry.accept(field(1)));
        assertThrows(IOException.class, () -> entry.accept(packet(SendOpcode.SPAWN_PLAYER, 5).array()));
        for (int id : new int[]{-1, 0, 1, 4}) assertThrows(IOException.class, () -> entry.accept(spawn(id)));
        for (var op : new SendOpcode[]{SendOpcode.MAGIC_ATTACK, SendOpcode.SHOW_MONSTER_HP}) {
            assertThrows(IOException.class, () -> entry.accept(packet(op, 8).array()));
        }
        assertEquals(1, entry.frames());
    }

    @Test void cannotSubstituteDuplicateSpawnsForAMissingPlayerOrSkipOwnCharacter() throws Exception {
        var entry = new ScratchLoginPeer.Field(3, 3);
        assertThrows(IOException.class, () -> entry.accept(barrier()));
        var partial = new ScratchLoginPeer.Field(3, 3);
        partial.accept(field(3));
        partial.accept(spawn(1));
        assertThrows(IOException.class, () -> partial.accept(spawn(1)));
        assertEquals(1, partial.uniqueSpawns());
        assertEquals(1, partial.spawns());
        assertThrows(IOException.class, () -> partial.accept(barrier()));
        assertFalse(partial.complete());
    }

    @Test void rejectsRepeatedSpawnEvenWhenEveryPlayerWasAlreadySeen() throws Exception {
        var entry = new ScratchLoginPeer.Field(2, 3);
        entry.accept(field(2));
        entry.accept(spawn(3));
        entry.accept(spawn(1));
        assertThrows(IOException.class, () -> entry.accept(spawn(3)));
        assertEquals(2, entry.uniqueSpawns());
        assertEquals(2, entry.spawns());
        assertEquals(3, entry.frames());
        assertFalse(entry.complete());
    }

    @Test void spawnMustFollowOwnFieldAndRemoveCannotBeHiddenByAnEarlierSpawn() throws Exception {
        var early = new ScratchLoginPeer.Field(1, 2);
        assertThrows(IOException.class, () -> early.accept(spawn(2)));
        assertEquals(0, early.uniqueSpawns());
        assertEquals(0, early.frames());
        byte[] removed = packet(SendOpcode.REMOVE_PLAYER_FROM_MAP, 6).putInt(2).array();
        assertThrows(IOException.class, () -> early.accept(removed));

        var online = new ScratchLoginPeer.Field(1, 2);
        online.accept(field(1));
        online.accept(spawn(2));
        assertEquals(1, online.uniqueSpawns());
        assertThrows(IOException.class, () -> online.accept(removed));
        assertFalse(online.complete());
        assertEquals(2, online.frames());
    }

    @Test void permitIsReleasedOnFailureAndDoesNotSpanWaitingForOtherPlayers() throws Exception {
        try (var fixture = new ScratchLoginPeer("FIXTURE_BURST 49001 49002 " + "x".repeat(32));
             var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            assertThrows(IOException.class, () -> fixture.withEntryPermit(() -> { throw new IOException(); }));
            var active = new CountDownLatch(8);
            var field = new CountDownLatch(1);
            var all = new CountDownLatch(9);
            var tasks = new ArrayList<Future<?>>();
            try {
                for (int i = 0; i < 9; i++) {
                    tasks.add(pool.submit(() -> {
                        fixture.withEntryPermit(() -> {
                            active.countDown();
                            assertTrue(field.await(10, TimeUnit.SECONDS));
                            return null;
                        });
                        all.countDown();
                        assertTrue(all.await(10, TimeUnit.SECONDS));
                        return null;
                    }));
                }
                assertTrue(active.await(5, TimeUnit.SECONDS));
                assertEquals(8, fixture.peakRequests());
                assertEquals(9, all.getCount());
            } finally {
                field.countDown();
            }
            for (var task : tasks) task.get(15, TimeUnit.SECONDS);
            assertEquals(8, fixture.peakRequests());
            assertEquals(0, all.getCount());
        }
    }
}
