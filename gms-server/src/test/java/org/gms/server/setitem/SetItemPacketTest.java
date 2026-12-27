package org.gms.server.setitem;

import org.gms.net.packet.Packet;
import org.gms.support.OfflineGameContext;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(OfflineGameContext.class)
class SetItemPacketTest {
    private static ByteBuffer body(Packet packet) {
        byte[] frame = packet.getBytes();
        assertTrue(frame.length <= 30000);
        ByteBuffer in = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(0x176, in.getShort());
        return in;
    }

    private static String text(ByteBuffer in) {
        byte[] text = new byte[in.getShort()];
        in.get(text);
        return new String(text, StandardCharsets.UTF_8);
    }

    @Test
    void everyEnabledDefinitionArrivesOnceWithActualRankAndNoStaleGear() throws IOException {
        var catalog = SetCatalog.read(List.of(), id -> true);
        var view = new SetWearing(catalog, Map.of(812, Map.of(5002198, 5002198),
                40, Map.of(1, 5000084, 2, 5000092)), Map.of(114, 1802771));
        var packets = SetItemManager.snapshot(view);
        Map<Integer, Map<String, Integer>> rows = new HashMap<>();
        for (int i = 0; i < packets.size(); i++) {
            var in = body(packets.get(i));
            int count = in.getShort();
            while (count-- > 0) {
                int id = in.getInt();
                assertEquals(1, in.get());
                assertFalse(text(in).isEmpty());
                int size = in.getShort();
                in.position(in.position() + size * 4);
                int fields = in.getShort();
                Map<String, Integer> values = new HashMap<>();
                while (fields-- > 0) values.put(in.getShort() + ":" + text(in), in.getInt());
                assertNull(rows.put(id, values));
            }
            boolean last = i + 1 == packets.size();
            if (last) {
                assertEquals(0x50, in.get());
                assertEquals(1, in.get());
                assertEquals(114, in.getShort());
                assertEquals(1802771, in.getInt());
            }
            assertEquals(i == 0 ? (last ? 0x53 : 0x54) : (last ? 0x56 : 0x55), in.get());
            assertFalse(in.hasRemaining());
        }
        assertEquals(catalog.definitions().keySet(), rows.keySet());
        assertEquals(80001037, rows.get(40).get("0:RIDE_PREVIEW"));
        assertTrue(rows.get(40).keySet().stream().allMatch(key -> key.startsWith("0:")));
        assertFalse(rows.get(252).containsKey("0:RIDE_PREVIEW"));
        assertEquals(9, rows.get(920).get("3:WATK"));
        assertEquals(3, rows.get(1023).get("1:MAGIC"));
        assertFalse(rows.get(1023).containsKey("2:MAGIC"));
        assertFalse(rows.get(1111).containsKey("1:WATK"));
        assertEquals(3, rows.get(1127).get("0:COMPLETE"));
        assertEquals(1, rows.get(1135).get("0:GROUP:5002887"));
        var current = rows.get(812);
        assertEquals(1, current.get("0:COUNT"));
        assertEquals(1, current.get("0:EXACT"));
        assertEquals(3, current.get("0:COMPLETE"));
        assertEquals(1, current.get("0:ACTIVE:5002198"));
        assertNull(current.get("0:ACTIVE:5002197"));
        assertEquals(8, current.get("1:WATK"));
        assertEquals(10, current.get("2:MAGIC"));
        assertEquals(18, current.get("3:WATK"));
        assertEquals(0, rows.get(813).get("0:COUNT"));
        assertEquals(1, rows.get(135).get("0:GROUP:5000240"));
        assertEquals(1, rows.get(135).get("0:GROUP:5000452"));
        assertEquals(3, rows.get(135).get("0:COMPLETE"));
        assertEquals(4, rows.get(512).get("0:COMPLETE"));
        for (int id : List.of(512, 743)) {
            var partial = rows.get(id);
            assertFalse(partial.containsKey("0:EXACT"));
            assertEquals(3, partial.get("1:WATK"));
            assertEquals(2, partial.get("2:WATK"));
            assertFalse(partial.containsKey("3:WATK"));
        }
        assertEquals(1, rows.get(416).get("0:GROUP:5001006"));
        assertEquals(1, rows.get(416).get("0:GROUP:5001007"));
    }

    @Test
    void emptyFullSnapshotClearsEverythingAndSingleReplyHasNoTrailer() {
        var in = body(PacketCreator.setBonusFrames(List.of(), true, Map.of()).getFirst());
        assertEquals(0, in.getShort());
        assertEquals(0x50, in.get());
        assertEquals(0, in.get());
        assertEquals(0x53, in.get());
        assertFalse(in.hasRemaining());
        byte[] off = PacketCreator.setBonusEntry(999, false, "", Set.of(), List.of());
        var single = body(PacketCreator.setBonusFrames(List.of(off), false, Map.of()).getFirst());
        assertEquals(1, single.getShort());
        assertEquals(999, single.getInt());
        assertEquals(0, single.get());
        assertEquals("", text(single));
        assertEquals(0, single.getShort());
        assertEquals(0, single.getShort());
        assertFalse(single.hasRemaining());
    }

    @Test
    void entriesNeverSplitAndOnlyFinalFrameCarriesPetSlots() {
        var frames = PacketCreator.setBonusFrames(Collections.nCopies(3, new byte[16000]), true, Map.of());
        assertEquals(3, frames.size());
        for (int i = 0; i < frames.size(); i++) {
            var in = body(frames.get(i));
            assertEquals(1, in.getShort());
            in.position(in.position() + 16000);
            if (i == 2) {
                assertEquals(0x50, in.get());
                assertEquals(0, in.get());
            }
            assertEquals(0x54 + i, in.get());
            assertFalse(in.hasRemaining());
        }
    }
}
