package org.gms.server.maps;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.constants.id.MapId;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.awt.Point;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class FieldPassageTest {
    private GenericPortal gate(int slot, int type, String name, int map, String to) {
        var p = new GenericPortal(type);
        p.setName(name);
        p.setId(slot);
        p.setPosition(new Point(12, 45));
        p.setTargetMapId(map);
        p.setTarget(to);
        return p;
    }

    @Test void nameBeforeUniqueReciprocalBeforeSpawn() {
        var exit = gate(2, 2, "out", 22, "in");
        var named = gate(3, 2, "in", 77, "other");
        var back = gate(4, 1, "back", 11, "out");
        var spawn = gate(0, 0, "sp", MapId.NONE, "");
        var more = gate(1, 0, "sp", MapId.NONE, "");
        var candidates = List.<Portal>of(named, back, more, spawn);
        assertSame(named, FieldPassage.landing(11, 22, exit, named, candidates));
        assertSame(back, FieldPassage.landing(11, 22, exit, null, candidates));
        back.setScriptName("locked");
        assertSame(spawn, FieldPassage.landing(11, 22, exit, null, candidates));
        named.setPortalStatus(false);
        assertNull(FieldPassage.landing(11, 22, exit, named, candidates));
        assertNull(FieldPassage.landing(22, 22, exit, null, candidates));
    }

    @Test void ambiguousReciprocalOrTouchDoesNotDropPlayerOnTrigger() {
        var exit = gate(2, 2, "west", 22, "east");
        var spawn = gate(3, 0, "sp", MapId.NONE, "");
        var touch = gate(0, 3, "trigger", 11, "west");
        var a = gate(1, 2, "a", 11, "west");
        var b = gate(2, 2, "b", 11, "west");
        assertSame(spawn, FieldPassage.landing(11, 22, exit, null, List.of(a,b,spawn)));
        assertNull(FieldPassage.landing(11, 22, exit, null, List.of(a,b,touch)));
        assertNull(FieldPassage.landing(11, 22, exit, null, List.of(touch)));
        assertFalse(FieldPassage.usable(gate(128, 0, "sp", MapId.NONE, "")));
    }

    @Test void doorSlotIsReservedAndOnlyManualZeroCanSubstituteForAbsentSpawn() {
        var exit = gate(2, 2, "out00", 120010100, "in01");
        var door = gate(128, 6, "in01", 100030400, "out00");
        var spawn = gate(0, 0, "sp", MapId.NONE, "");
        var manual = gate(0, 2, "out", 101030001, "");
        assertSame(spawn, FieldPassage.landing(100030400, 120010100, exit, door, List.of(door, spawn)));
        assertSame(manual, FieldPassage.landing(450007230, 450007240, exit, null, List.of(manual)));
        manual.setScriptName("event");
        assertNull(FieldPassage.landing(450007230, 450007240, exit, null, List.of(manual)));
    }

    @Test void invalidDestinationsDoNotLoadMaps() {
        var player = mock(Character.class);
        assertNull(FieldPassage.destination(player, -1));
        assertNull(FieldPassage.destination(player, MapId.NONE));
        verifyNoInteractions(player);
        when(player.getWarpMap(23)).thenReturn(mock(MapleMap.class));
        assertNull(FieldPassage.destination(player, 23));
    }

    @Test void scriptFallbackRequiresExactFieldAndDoor() {
        assertEquals(910000000, FieldPassage.target(241020100, "market00", "market30"));
        assertEquals(910001000, FieldPassage.target(241020120, "profession", "profession31"));
        assertEquals(101020400, FieldPassage.target(331001000, "kine_gate", "kine_gate"));
        assertEquals(331001000, FieldPassage.target(101020400, "kine_gate", "kine_gate"));
        assertEquals(MapId.NONE, FieldPassage.target(241020100, "market00", "market29"));
        assertEquals(MapId.NONE, FieldPassage.target(241020100, "side", "market30"));
        assertEquals(MapId.NONE, FieldPassage.target(0, "market00", "market30"));
    }

    @Test void towerWithoutLevelDoesNotLoadAndGhostHouseHasBothDirections() {
        var player = mock(Character.class);
        var home = mock(MapleMap.class);
        var up = gate(4, 7, "up00", MapId.NONE, "");
        up.setScriptName("2ndTowerTop");
        when(player.getMapId()).thenReturn(211060400);
        when(player.getMap()).thenReturn(home);
        when(player.isAlive()).thenReturn(true);
        when(home.getPortal(4)).thenReturn(up);
        when(player.getLevel()).thenReturn(109);
        assertFalse(FieldPassage.missingScript(player, up));
        verify(player, never()).getWarpMap(anyInt());
        assertEquals(223010110, FieldPassage.target(223010100, "in00", "in_ghostHouse"));
        assertEquals(223010100, FieldPassage.target(223010110, "out00", "out_ghostHouse"));
        assertEquals(MapId.NONE, FieldPassage.target(223010110, "in00", "in_ghostHouse"));
    }

    @Test void recheckSourceAndRestrictionsBeforeChangingMap() {
        var exit = gate(5, 8, "kine_gate", MapId.NONE, "");
        exit.setScriptName("kine_gate");
        var player = mock(Character.class);
        var origin = mock(MapleMap.class);
        var target = mock(MapleMap.class);
        when(player.getMapId()).thenReturn(101020400);
        when(player.getMap()).thenReturn(origin);
        when(player.isAlive()).thenReturn(true);
        assertFalse(FieldPassage.missingScript(player, exit));
        when(origin.getPortal(5)).thenReturn(exit);
        when(player.isChangingMaps()).thenReturn(true);
        assertFalse(FieldPassage.missingScript(player, exit));
        verify(player, never()).getWarpMap(anyInt());
        when(player.isChangingMaps()).thenReturn(false);
        when(player.getWarpMap(331001000)).thenReturn(target);
        when(target.getId()).thenReturn(331001000);
        assertFalse(FieldPassage.missingScript(player, exit));
        var landing = gate(4, 8, "kine_gate", MapId.NONE, "");
        when(target.getPortal("kine_gate")).thenReturn(landing);
        doAnswer(call -> {
            when(player.getMapId()).thenReturn(331001000);
            return null;
        }).when(player).changeMap(target, landing);
        assertTrue(FieldPassage.missingScript(player, exit));
        verify(player).changeMap(target, landing);
    }

    private static final int PORT = 104000000, CITY = 740000000, PRICE = 30440;

    private Character traveller(MapleMap to) {
        var p = spy(Character.getDefault(mock(Client.class)));
        var home = mock(MapleMap.class);
        when(home.getId()).thenReturn(PORT);
        when(to.getId()).thenReturn(CITY);
        when(to.getPortal(0)).thenReturn(gate(0, 0, "sp", MapId.NONE, ""));
        doReturn(home).when(p).getMap();
        doReturn(PORT).when(p).getMapId();
        doReturn(true).when(p).isLoggedInWorld();
        doReturn(false).when(p).isChangingMaps();
        doReturn(to).when(p).getWarpMap(CITY);
        p.setMeso(PRICE);
        return p;
    }

    @Test void correctFareAndRouteRequiredEvenAfterQuote() {
        var p = traveller(mock(MapleMap.class));
        assertEquals(PRICE, p.worldTourFare(CITY));
        assertFalse(p.travelWorldTour(PORT, CITY, 0, PRICE - 1, false));
        assertFalse(p.travelWorldTour(PORT, CITY, 1, PRICE, false));
        assertFalse(p.travelWorldTour(PORT, CITY, 0, 0, true));
        p.setMeso(PRICE - 1);
        assertFalse(p.travelWorldTour(PORT, CITY, 0, PRICE, false));
        assertEquals(PRICE - 1, p.getMeso());
        verify(p, never()).changeMap(any(MapleMap.class), any(Portal.class));
    }

    @Test void failedWarpRefundsAndKeepsTicket() {
        var to = mock(MapleMap.class);
        var p = traveller(to);
        doNothing().when(p).changeMap(eq(to), any(Portal.class));
        assertFalse(p.travelWorldTour(PORT, CITY, 0, PRICE, false));
        assertEquals(PRICE, p.getMeso());
        assertEquals(-1, p.peekSavedLocation("WORLDTOUR"));
        doThrow(IllegalStateException.class).when(p).changeMap(eq(to), any(Portal.class));
        assertThrows(IllegalStateException.class, () -> p.travelWorldTour(PORT, CITY, 0, PRICE, false));
        assertEquals(PRICE, p.getMeso());
    }

    @Test void successfulTourReservesOnceAndOnlyReturnsToSavedDeparture() {
        var to = mock(MapleMap.class);
        var p = traveller(to);
        var home = p.getMap();
        doAnswer(call -> {
            assertEquals(0, p.getMeso());
            assertFalse(p.travelWorldTour(PORT, CITY, 0, PRICE, false));
            doReturn(to).when(p).getMap();
            doReturn(CITY).when(p).getMapId();
            return null;
        }).when(p).changeMap(eq(to), any(Portal.class));
        assertTrue(p.travelWorldTour(PORT, CITY, 0, PRICE, false));
        assertEquals(0, p.getMeso());
        assertEquals(PORT, p.peekSavedLocation("WORLDTOUR"));
        assertFalse(p.travelWorldTour(CITY, 100000000, 0, 0, true));
        doReturn(home).when(p).getWarpMap(PORT);
        when(home.getPortal(0)).thenReturn(gate(0, 0, "sp", MapId.NONE, ""));
        doReturn(null).when(p).channelActivity();
        doAnswer(call -> {
            doReturn(home).when(p).getMap();
            doReturn(PORT).when(p).getMapId();
            return null;
        }).when(p).changeMap(eq(home), any(Portal.class));
        assertTrue(p.travelWorldTour(CITY, PORT, 0, 0, true));
        assertEquals(-1, p.peekSavedLocation("WORLDTOUR"));
    }
}
