package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.server.quest.Quest;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WorldMapQuestMarksHandlerTest {
    @Test void marksEachNpcInItsOwnMapsAndCombinesOnlyOverlaps() {
        var self = mock(Character.class);
        Quest quest = mock(Quest.class), outside = mock(Quest.class), bad = mock(Quest.class);
        when(bad.getNpcRequirement(false)).thenThrow(new IllegalStateException());
        when(quest.getNpcRequirement(false)).thenReturn(1);
        when(quest.getNpcRequirement(true)).thenReturn(2);
        when(quest.canStart(self, 1, false)).thenReturn(true);
        when(quest.canComplete(self, 2, false)).thenReturn(true);
        when(outside.getNpcRequirement(false)).thenReturn(3);
        when(outside.getNpcRequirement(true)).thenReturn(4);
        var locations = Map.of(1, List.of(241000100, 241000101), 2, List.of(241000101, 241000102));
        var flags = WorldMapQuestMarksHandler.collect(self, locations, new Quest[]{bad, null, outside, quest});
        assertEquals(Map.of(241000100, 1, 241000101, 3, 241000102, 2), flags);
        verify(outside, never()).canStart(self, 3, false);
        verify(outside, never()).canComplete(self, 4, false);
        var body = ByteBuffer.wrap(WorldMapQuestMarksHandler.serialize(24, flags));
        assertEquals(24, body.getInt());
        assertEquals(3, body.getShort());
        for (int id = 241000100; id <= 241000102; ++id) {
            assertEquals(id, body.getInt());
            assertEquals(flags.get(id).intValue(), body.get());
        }
        assertFalse(body.hasRemaining());
    }

    @Test void payloadCountAndLengthRespectTheClientDecoderLimit() {
        Map<Integer, Integer> flags = new TreeMap<>();
        for (int id = 0; id < 10000; ++id) flags.put(id, 1);
        var body = ByteBuffer.wrap(WorldMapQuestMarksHandler.serialize(0, flags));
        assertEquals(0, body.getInt());
        assertEquals(9999, body.getShort());
        assertEquals(9999 * 5, body.remaining());
        assertEquals(0, body.getInt());
        assertEquals(6, WorldMapQuestMarksHandler.serialize(24, Map.of()).length);
    }
}
