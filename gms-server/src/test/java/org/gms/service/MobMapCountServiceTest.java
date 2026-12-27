package org.gms.service;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.provider.Data;
import org.gms.provider.DataDirectoryEntry;
import org.gms.provider.DataFileEntry;
import org.gms.provider.DataProvider;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.gms.service.MobMapCountService.Request.DROP;
import static org.gms.service.MobMapCountService.Request.QUEST;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MobMapCountServiceTest {
    private final DataProvider source = mock(DataProvider.class);
    private final DataDirectoryEntry root = mock(DataDirectoryEntry.class);
    private final List<DataFileEntry> files = new ArrayList<>();
    private final MobMapCountService.Load load = new MobMapCountService.Load();

    MobMapCountServiceTest() {
        when(source.getRoot()).thenReturn(root);
        when(root.getFiles()).thenReturn(files);
    }

    private static Data node(Object value) {
        Data d = mock(Data.class);
        when(d.getData()).thenReturn(value);
        return d;
    }

    private static Data life(String type, Object id) {
        Data d = node(null), kind = node(type), number = node(id);
        when(d.getChildByPath("type")).thenReturn(kind);
        when(d.getChildByPath("id")).thenReturn(number);
        return d;
    }

    private void field(String name, Object link, Data... rows) {
        DataFileEntry file = mock(DataFileEntry.class);
        when(file.getName()).thenReturn(name);
        files.add(file);
        Data map = node(null), info = node(null), group = node(null), target = node(link);
        when(map.getChildByPath("info")).thenReturn(info);
        when(info.getChildByPath("link")).thenReturn(target);
        when(map.getChildByPath("life")).thenReturn(group);
        when(group.iterator()).thenAnswer(a -> List.of(rows).iterator());
        when(source.getData(name)).thenReturn(map);
    }

    @Test void monsterAndNpcSharingAnIdDoNotBorrowEachOthersMaps() {
        field("241000101.img", 241000100);
        field("241000100.img", null, life("n", "2230100"), life("n", 2230100));
        field("000001604.img", null, life("m", "2230100"), life("m", 2230100));
        field("100000005.img", null, life("m", "2230100"), life("n", 42));
        field("400000000.img", null, life("n", "2230100"), life("n", 0), life("m", "42%"));
        field("400000001.img", 400000099);
        load.build(source);
        assertTrue(load.ready());
        var result = load.snapshot();
        assertEquals(Map.of(2230100, Map.of(1604, 2, 100000005, 1)), result.mobs);
        assertEquals(List.of(1604, 100000005), List.copyOf(result.mobs.get(2230100).keySet()));
        assertEquals(Map.of(24, Map.of(2230100, List.of(241000100, 241000101)),
                10, Map.of(42, List.of(100000005)), 40, Map.of(2230100, List.of(400000000))), result.npcs);
        assertEquals(1604, result.first.get(2230100));
        assertThrows(UnsupportedOperationException.class, () -> result.npcs.get(24).get(2230100).clear());
        assertThrows(UnsupportedOperationException.class, () -> result.npcs.get(24).clear());
        assertThrows(UnsupportedOperationException.class, () -> result.mobs.get(2230100).clear());
    }

    private static Client session() {
        Client client = mock(Client.class);
        Character player = mock(Character.class);
        when(client.getPlayer()).thenReturn(player);
        when(client.isSessionActive()).thenReturn(true);
        when(player.getClient()).thenReturn(client);
        when(player.getId()).thenReturn(12);
        when(player.isLoggedInWorld()).thenReturn(true);
        return client;
    }

    @Test void warmingCoalescesBothWindowsAndNeverReplaysIntoAnOldSession() {
        Client client = session(), gone = session(), switched = session();
        List<Integer> sent = new ArrayList<>();
        load.whenReady(client, QUEST, 1, (c, n) -> sent.add(n));
        load.whenReady(client, QUEST, 24, (c, n) -> sent.add(n));
        load.whenReady(client, DROP, 100, (c, n) -> sent.add(n));
        load.whenReady(client, DROP, 200, (c, n) -> sent.add(n));
        load.whenReady(gone, DROP, 300, (c, n) -> sent.add(n));
        load.whenReady(switched, DROP, 400, (c, n) -> sent.add(n));
        when(gone.isSessionActive()).thenReturn(false);
        when(switched.getPlayer().getId()).thenReturn(99);
        verify(source, never()).getRoot();
        assertTrue(sent.isEmpty());
        load.build(source);
        assertEquals(List.of(24, 200), sent);
        load.whenReady(client, QUEST, 40, (c, n) -> sent.add(n));
        assertEquals(List.of(24, 200, 40), sent);
        verify(source, times(1)).getRoot();
    }

    @Test void stopDuringLoadingPreventsPartialPublicationOrDelayedSends() {
        field("000000000.img", null, life("n", 9));
        field("000000001.img", null, life("n", 8));
        when(source.getData("Map/Map0/000000000.img")).thenAnswer(a -> {
            load.stop();
            return null;
        });
        load.whenReady(session(), QUEST, 0, (c, n) -> fail("late response"));
        load.build(source);
        assertFalse(load.ready());
        assertTrue(load.snapshot().npcs.isEmpty());
        verify(source, never()).getData("000000001.img");
    }

    @Test void failedProviderAnswersWaitingAndNewQuestRequestsWithoutRepeatingDrops() {
        Client client = session();
        List<Integer> sent = new ArrayList<>();
        load.whenReady(client, QUEST, 1, (c, n) -> sent.add(n));
        load.whenReady(client, DROP, 2, (c, n) -> sent.add(n));
        load.fail(new IllegalStateException("synthetic provider failure"));
        load.whenReady(client, QUEST, 3, (c, n) -> sent.add(n));
        load.whenReady(client, DROP, 4, (c, n) -> sent.add(n));
        assertFalse(load.ready());
        assertTrue(load.snapshot().npcs.isEmpty());
        assertEquals(List.of(1, 3), sent);
        load.stop();
        load.whenReady(client, QUEST, 5, (c, n) -> fail("stopped server answered"));
    }

    @Test void interruptedLastMapCompletesQuestWithAnEmptySnapshot() throws InterruptedException {
        Client client = session();
        List<Integer> sent = new ArrayList<>();
        field("000000000.img", null, life("n", 9));
        when(source.getData("Map/Map0/000000000.img")).thenAnswer(a -> {
            Thread.currentThread().interrupt();
            return null;
        });
        load.whenReady(client, QUEST, 10, (c, n) -> sent.add(n));
        Thread.ofVirtual().start(() -> load.build(source)).join();
        assertFalse(load.ready());
        assertTrue(load.snapshot().npcs.isEmpty());
        assertEquals(List.of(10), sent);
    }
}
