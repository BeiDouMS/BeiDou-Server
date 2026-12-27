package org.gms.server.life;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.QuestStatus;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.Packet;
import org.gms.net.server.channel.handlers.NPCTalkHandler;
import org.gms.net.server.coordinator.world.MonsterAggroCoordinator;
import org.gms.scripting.AbstractPlayerInteraction;
import org.gms.scripting.npc.NPCScriptManager;
import org.gms.server.maps.MapleMap;
import org.gms.server.quest.Quest;
import org.gms.support.OfflineGameContext;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;

import java.awt.Point;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class NpcVisibilityTest {
    private static final LocalDateTime START = LocalDateTime.of(2025, 8, 20, 9, 0);
    private static final int[][] FLAGS = {
            {3005265,38200,65}, {3007154,36540,54}, {3007155,36540,55},
            {3007156,36540,56}, {3007157,36540,57}
    };

    private static NPC npc(int id) {
        NPC n = new NPC(id,new NPCStats("guide"));
        n.setPosition(new Point(14, 28));
        n.setObjectId(id + 123);
        return n;
    }

    private static Character viewer(MapleMap m) {
        var p = mock(Character.class);
        var c = mock(Client.class);
        when(c.getPlayer()).thenReturn(p);
        when(p.getClient()).thenReturn(c);
        when(p.getMap()).thenReturn(m);
        when(p.getMapId()).thenReturn(410007521);
        when(p.isLoggedInWorld()).thenReturn(true);
        when(p.isAlive()).thenReturn(true);
        return p;
    }

    private static List<Packet> packets(Character p, int count) {
        var args = ArgumentCaptor.forClass(Packet.class);
        verify(p.getClient(),times(count)).sendPacket(args.capture());
        return args.getAllValues();
    }

    private static void spawn(Character p, NPC npc) {
        var bytes = packets(p,2);
        var spawn = ByteBuffer.wrap(bytes.get(0).getBytes()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(SendOpcode.SPAWN_NPC.getValue(),spawn.getShort());
        assertEquals(npc.getObjectId(),spawn.getInt());
        assertEquals(npc.getId(),spawn.getInt());
        assertArrayEquals(PacketCreator.spawnNPCRequestController(npc,true).getBytes(),bytes.get(1).getBytes());
    }

    private static void destroy(Character p, NPC npc) {
        var bytes = packets(p,2);
        assertArrayEquals(PacketCreator.removeNPCController(npc.getObjectId()).getBytes(),bytes.get(0).getBytes());
        assertArrayEquals(PacketCreator.removeNPC(npc.getObjectId()).getBytes(),bytes.get(1).getBytes());
    }

    @Test void exactlyTheseSevenHaveConditions() {
        var player = mock(Character.class);
        for (int id : List.of(3005265,3007044,3007154,3007155,3007156,3007157,9010112)) {
            assertTrue(NpcVisibility.conditional(id));
            assertFalse(NpcVisibility.visible(id,null,START));
        }
        for (int id : List.of(3005264,3005266,3007043,3007045,3007153,3007158,9010111,9010113,9000020)) {
            assertFalse(NpcVisibility.conditional(id));
            assertTrue(NpcVisibility.visible(id,player,START.minusYears(1)));
        }
        verifyNoInteractions(player);
    }

    @Test void eachNpcUsesOnlyItsOwnQuestAndExactFlag() {
        for (int[] row : FLAGS) {
            int id = row[0], quest = row[1], key = row[2];
            var p = mock(Character.class);
            when(p.peekQuestFlag(quest,key+1)).thenReturn("h1");
            when(p.peekQuestFlag(quest+1,key)).thenReturn("h1");
            for (String value : List.of("","h0","h10","H1","1","h1 ")) {
                when(p.peekQuestFlag(quest,key)).thenReturn(value);
                assertFalse(NpcVisibility.visible(id,p,START),"unexpected flag "+id+" "+value);
            }
            when(p.peekQuestFlag(quest,key)).thenReturn("h1");
            assertTrue(NpcVisibility.visible(id,p,START));
        }
    }

    @Test void readDoesNotCreateQuestAndSignedIdKeepsTheSameProgress() {
        Character p = Character.getDefault(mock(Client.class));
        Quest quest = mock(Quest.class);
        when(quest.getId()).thenReturn((short)36540);
        assertEquals("",p.peekQuestFlag(36540,54));
        assertNull(p.getQuestNoAdd(quest));
        var status = p.getQuest(quest);
        status.setProgress(54,"h1");
        assertEquals("h1",p.peekQuestFlag((short)36540,54));
        assertTrue(NpcVisibility.visible(3007154,p,START));
        assertFalse(NpcVisibility.visible(3007155,p,START));
        assertEquals("",p.peekQuestFlag(36540,55));
        status.setProgress(54,"h0");
        assertFalse(NpcVisibility.visible(3007154,p,START));
        Quest completion = mock(Quest.class);
        when(completion.getId()).thenReturn((short)38653);
        assertFalse(NpcVisibility.visible(3007044,p,START));
        assertNull(p.getQuestNoAdd(completion));
        QuestStatus record = p.getQuest(completion);
        record.setStatus(QuestStatus.Status.STARTED);
        assertFalse(NpcVisibility.visible(3007044,p,START));
        record.setStatus(QuestStatus.Status.COMPLETED);
        assertTrue(NpcVisibility.visible(3007044,p,START));
    }

    @Test void eventTimeIsInclusiveToTheNanosecond() {
        var p = mock(Character.class);
        assertFalse(NpcVisibility.visible(9010112,p,START.minusNanos(1)));
        assertTrue(NpcVisibility.visible(9010112,p,START));
        assertTrue(NpcVisibility.visible(9010112,p,START.plusNanos(1)));
        verifyNoInteractions(p);
    }

    @Test void spawnAndControllerArePersonalAndOrdinaryNpcIsUnchanged() {
        var hidden = viewer(null);
        var allowed = viewer(null);
        var n = npc(3007155);
        when(hidden.peekQuestFlag(36540,55)).thenReturn("h0");
        when(allowed.peekQuestFlag(36540,55)).thenReturn("h1");
        n.sendSpawnData(hidden.getClient());
        n.sendSpawnData(allowed.getClient());
        packets(hidden,0);
        spawn(allowed,n);
        n.setHide(true);
        n.sendSpawnData(allowed.getClient());
        packets(allowed,2);
        var guide = npc(9000020);
        guide.sendSpawnData(hidden.getClient());
        spawn(hidden,guide);
    }

    @Test void refreshIsRestrictedToRelevantQuestAndStationaryViewer() {
        MapleMap map = mock(MapleMap.class);
        var p = viewer(map);
        var a = npc(3005265);
        var b = npc(3007044);
        var c = npc(3007155);
        when(map.getMapObjects()).thenReturn(List.of(a,b,c,npc(9010112),npc(9000020)));
        when(p.peekQuestFlag(38200,65)).thenReturn("h1");
        NpcVisibility.refresh(p,123);
        verify(map,never()).getMapObjects();
        NpcVisibility.refresh(p,(short)38200);
        spawn(p,a);
        clearInvocations(p.getClient());
        NpcVisibility.refresh(p,(short)38653);
        destroy(p,b);
        clearInvocations(p.getClient());
        when(p.getQuestStatus(38653)).thenReturn((byte)2);
        NpcVisibility.refresh(p,38653);
        spawn(p,b);
        clearInvocations(p.getClient());
        NpcVisibility.refresh(p,(short)36540);
        destroy(p,c);
        clearInvocations(p.getClient());
        when(p.isChangingMaps()).thenReturn(true);
        NpcVisibility.refresh(p,38200);
        when(p.isChangingMaps()).thenReturn(false);
        when(p.isLoggedInWorld()).thenReturn(false);
        NpcVisibility.refresh(p,38200);
        packets(p,0);
    }

    @Test void characterAndScriptQuestUpdatesRefreshTheAffectedNpc() {
        var map = mock(MapleMap.class);
        var client = mock(Client.class);
        var player = spy(Character.getDefault(client));
        when(client.getPlayer()).thenReturn(player);
        doReturn(client).when(player).getClient();
        doReturn(map).when(player).getMap();
        doReturn(true).when(player).isLoggedInWorld();
        doReturn(false).when(player).isChangingMaps();
        doNothing().when(player).announceUpdateQuest(any(),any(Object[].class));
        var flags = npc(3007156);
        var status = npc(3007044);
        when(map.getMapObjects()).thenReturn(List.of(flags,status,npc(3005265),npc(9000020)));
        Quest tracked = mock(Quest.class), completion = mock(Quest.class);
        when(tracked.getId()).thenReturn((short)36540);
        when(completion.getId()).thenReturn((short)38653);
        when(completion.isSameDayRepeatable()).thenReturn(true);
        var api = new AbstractPlayerInteraction(client);
        try (var quests = mockStatic(Quest.class)) {
            quests.when(() -> Quest.getInstance(anyInt())).thenAnswer(call ->
                    (((Integer)call.getArgument(0)) & 0xffff) == 36540 ? tracked : completion);
            player.getQuest(tracked).setProgress(57,"h1");
            clearInvocations(client);
            player.setQuestProgress(36540,56,"h1");
            spawn(player,flags);
            clearInvocations(client);
            api.resetQuestProgress(36540,56);
            assertEquals("000",player.peekQuestFlag(36540,56));
            assertEquals("h1",player.peekQuestFlag(36540,57));
            destroy(player,flags);
            clearInvocations(client);
            player.setQuestProgress(36540,56,"h1");
            spawn(player,flags);
            clearInvocations(client);
            api.resetAllQuestProgress(36540);
            assertEquals("000",player.peekQuestFlag(36540,56));
            assertEquals("000",player.peekQuestFlag(36540,57));
            destroy(player,flags);
            clearInvocations(client);
            player.updateQuestStatus(new QuestStatus(completion,QuestStatus.Status.COMPLETED));
            spawn(player,status);
            clearInvocations(client);
            player.updateQuestStatus(new QuestStatus(completion,QuestStatus.Status.NOT_STARTED));
            destroy(player,status);
        }
    }

    @Test void dynamicSpawnRespectsPersonalFlagsAndMapMembership() {
        var map = mock(MapleMap.class);
        doCallRealMethod().when(map).broadcastNpcSpawn(any());
        var on = viewer(map);
        var off = viewer(map);
        var moving = viewer(map);
        var away = viewer(null);
        for (Character p : List.of(on,moving,away)) when(p.peekQuestFlag(38200,65)).thenReturn("h1");
        when(moving.isChangingMaps()).thenReturn(true);
        when(map.getCharacters()).thenReturn(List.of(on,off,moving,away));
        var n = npc(3005265);
        map.broadcastNpcSpawn(n);
        spawn(on,n);
        packets(off,0);
        packets(moving,0);
        packets(away,0);
        verify(map,never()).broadcastMessage(any(Packet.class));
        map.broadcastNpcSpawn(npc(9000020));
        verify(map).broadcastMessage(any(Packet.class));
    }

    @Test void mapToggleHidesAllThenRestoresOnlyEligiblePlayers() {
        MapleMap map;
        // The aggro coordinator normally enrolls a live map with the server scheduler.
        try (var unused = mockConstruction(MonsterAggroCoordinator.class)) {
            map = spy(new MapleMap(410007521,0,1,410007520,1f));
        }
        var on = viewer(map);
        var off = viewer(map);
        when(on.peekQuestFlag(36540,55)).thenReturn("h1");
        doReturn(List.of(on,off)).when(map).getCharacters();
        var n = npc(3007155);
        map.addMapObject(n);
        map.toggleHiddenNPC(n.getId());
        assertTrue(n.isHidden());
        destroy(on,n);
        destroy(off,n);
        clearInvocations(on.getClient(),off.getClient());
        map.toggleHiddenNPC(n.getId());
        assertFalse(n.isHidden());
        spawn(on,n);
        destroy(off,n);
    }

    @Test void talkRechecksFreshConditionBeforeAnyNpcHandlerRuns() {
        var map = mock(MapleMap.class);
        var viewer = viewer(map);
        var c = viewer.getClient();
        var n = spy(npc(3007155));
        int oid = n.getObjectId();
        when(map.getMapObject(oid)).thenReturn(n);
        doReturn(false).when(n).hasTrunk();
        doReturn(false).when(n).hasStoreBank();
        var input = mock(InPacket.class);
        when(input.readInt()).thenReturn(oid);
        var scripts = mock(NPCScriptManager.class);
        try (var resolver = mockStatic(NPCScriptManager.class)) {
            resolver.when(NPCScriptManager::getInstance).thenReturn(scripts);
            when(scripts.startMapNpc(c,n.getId(),oid)).thenReturn(true);
            var handler = new NPCTalkHandler();
            when(viewer.peekQuestFlag(36540,55)).thenReturn("h0");
            handler.handlePacket(input,c);
            verify(n,never()).hasStoreBank();
            verify(n,never()).hasTrunk();
            verifyNoInteractions(scripts);
            assertArrayEquals(PacketCreator.enableActions().getBytes(),packets(viewer,1).getFirst().getBytes());
            when(viewer.peekQuestFlag(36540,55)).thenReturn("h1");
            handler.handlePacket(input,c);
            verify(scripts).startMapNpc(c,n.getId(),oid);
            when(viewer.peekQuestFlag(36540,55)).thenReturn("");
            handler.handlePacket(input,c);
            verifyNoMoreInteractions(scripts);
            packets(viewer,2);
        }
    }
}
