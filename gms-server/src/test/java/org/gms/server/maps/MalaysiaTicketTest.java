package org.gms.server.maps;

import com.oracle.truffle.js.scriptengine.GraalJSScriptEngine;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.manager.ServerManager;
import org.gms.scripting.npc.NPCConversationManager;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.context.ApplicationContext;

import javax.script.ScriptContext;
import java.awt.Point;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Real Character wallet, ticket and travel methods. Only physical transfer and packets are isolated. */
@ExtendWith(OfflineGameContext.class)
class MalaysiaTicketTest {
    private static final int START = 540000000, TOWN = 550000000, LOCAL = 551000000;
    private static final int SHUTTLE = 541000000, PORT = 104000000;
    private final Map<Integer, MapleMap> fields = new HashMap<>();
    private Character p;
    private MapleMap current;
    private boolean drop;
    private int transfers;

    @BeforeEach void setup() {
        p = spy(Character.getDefault(mock(Client.class)));
        for (int id : List.of(START,TOWN,LOCAL,SHUTTLE,PORT)) {
            var field = mock(MapleMap.class);
            when(field.getId()).thenReturn(id);
            fields.put(id,field);
            doReturn(field).when(p).getWarpMap(id);
        }
        landing(START,0);
        landing(TOWN,0);
        landing(TOWN,4);
        landing(LOCAL,2);
        landing(SHUTTLE,4);
        landing(SHUTTLE,0);
        landing(PORT,0);
        current = fields.get(START);
        doAnswer(call -> current).when(p).getMap();
        doAnswer(call -> current.getId()).when(p).getMapId();
        doReturn(true).when(p).isLoggedInWorld();
        doReturn(false).when(p).isChangingMaps();
        doAnswer(call -> {
            MapleMap target = call.getArgument(0);
            Portal door = call.getArgument(1);
            assertSame(target.getPortal(door.getId()),door);
            ++transfers;
            if (!drop) current = target;
            return null;
        }).when(p).changeMap(any(MapleMap.class),any(Portal.class));
        p.setMeso(62000);
    }

    private void landing(int map, int slot) {
        var gate = new GenericPortal(0);
        gate.setId(slot);
        gate.setPosition(new Point(4,8));
        when(fields.get(map).getPortal(slot)).thenReturn(gate);
    }

    private void state(int map, long balance, int ticket) {
        assertEquals(map,p.getMapId());
        assertEquals(balance,p.getMeso());
        assertEquals(ticket,p.peekSavedLocation("WORLDTOUR"));
    }

    @Test void warpKeepsFallbackExitsButCannotIssueOrReplaceATicket() {
        current = fields.get(PORT);
        p.saveLocationOnWarp();
        state(PORT,62000,-1);
        assertEquals(PORT,p.peekSavedLocation("FREE_MARKET"));
        current = fields.get(TOWN);
        assertTrue(p.travelMalaysia(TOWN,SHUTTLE,4,0));
        state(SHUTTLE,62000,-1);
        current = fields.get(START);
        assertTrue(p.travelMalaysia(START,TOWN,0,42000));
        p.saveLocationOnWarp();
        state(TOWN,20000,START);
        assertEquals(PORT,p.peekSavedLocation("FREE_MARKET"));
    }

    @Test void classicGuideHonoursFlatFaresAndOnlyIssuesTicketsOnArrival() {
        current = fields.get(SHUTTLE);
        assertFalse(p.travelClassicTour(SHUTTLE,TOWN,10000));
        when(current.containsNPC(9000020)).thenReturn(true);
        assertFalse(p.travelClassicTour(SHUTTLE,TOWN,3000));
        assertFalse(p.travelClassicTour(SHUTTLE,800000000,3000));
        drop = true;
        assertFalse(p.travelClassicTour(SHUTTLE,TOWN,10000));
        state(SHUTTLE,62000,-1);
        drop = false;
        assertTrue(p.travelClassicTour(SHUTTLE,TOWN,10000));
        state(TOWN,52000,SHUTTLE);
        assertTrue(p.travelWorldTour(TOWN,SHUTTLE,0,0,true));
        state(SHUTTLE,52000,-1);
        current = fields.get(PORT);
        when(current.containsNPC(9000020)).thenReturn(true);
        var shrine = mock(MapleMap.class);
        when(shrine.getId()).thenReturn(800000000);
        fields.put(800000000,shrine);
        doReturn(shrine).when(p).getWarpMap(800000000);
        landing(800000000,0);
        assertTrue(p.travelClassicTour(PORT,800000000,3000));
        state(800000000,49000,PORT);
    }

    @Test void exactFourLegTripPreservesTicketAcrossPaidLocalTransfers() {
        assertTrue(p.travelMalaysia(START,TOWN,0,42000));
        state(TOWN,20000,START);
        assertFalse(p.travelMalaysia(TOWN,SHUTTLE,4,0));
        assertFalse(p.travelWorldTour(TOWN,PORT,0,0,true));
        assertTrue(p.travelMalaysia(TOWN,LOCAL,2,10000));
        state(LOCAL,10000,START);
        assertTrue(p.travelMalaysia(LOCAL,TOWN,4,10000));
        state(TOWN,0,START);
        assertTrue(p.travelWorldTour(TOWN,START,0,0,true));
        state(START,0,-1);
        assertEquals(4,transfers);
    }

    @Test void noTicketOnlyAllowsTheExistingFreeShuttle() {
        current = fields.get(TOWN);
        p.setMeso(0);
        assertFalse(p.travelMalaysia(TOWN,SHUTTLE,0,0));
        assertFalse(p.travelMalaysia(TOWN,START,0,0));
        assertFalse(p.travelMalaysia(TOWN,LOCAL,2,0));
        assertTrue(p.travelMalaysia(TOWN,SHUTTLE,4,0));
        state(SHUTTLE,0,-1);
        assertEquals(1,transfers);
    }

    @Test void wrongSourceDestinationSlotPriceBalanceAndClosedPortalNeverDebit() {
        assertFalse(p.travelMalaysia(TOWN,LOCAL,2,10000));
        assertFalse(p.travelMalaysia(START,TOWN,4,42000));
        assertFalse(p.travelMalaysia(START,LOCAL,0,42000));
        assertFalse(p.travelMalaysia(START,TOWN,0,41999));
        assertFalse(p.travelMalaysia(START,TOWN,0,42001));
        assertFalse(p.travelMalaysia(START,TOWN,0,0));
        fields.get(TOWN).getPortal(0).setPortalStatus(false);
        assertFalse(p.travelMalaysia(START,TOWN,0,42000));
        state(START,62000,-1);
        fields.get(TOWN).getPortal(0).setPortalStatus(true);
        p.setMeso(41999);
        assertFalse(p.travelMalaysia(START,TOWN,0,42000));
        state(START,41999,-1);
        assertEquals(0,transfers);
    }

    @Test void paidAndFreeFailuresLeaveExistingTicketAndFundsUnchanged() {
        current = fields.get(PORT);
        assertTrue(p.travelWorldTour(PORT,TOWN,4,22840,false));
        state(TOWN,39160,PORT);
        drop = true;
        assertFalse(p.travelMalaysia(TOWN,LOCAL,2,10000));
        assertFalse(p.travelWorldTour(TOWN,PORT,0,0,true));
        state(TOWN,39160,PORT);
        current = fields.get(START);
        assertFalse(p.travelMalaysia(START,TOWN,0,42000));
        p.setMeso(42000);
        assertFalse(p.travelMalaysia(START,TOWN,0,42000));
        state(START,42000,PORT);
        doThrow(IllegalStateException.class).when(p).changeMap(eq(fields.get(TOWN)),any(Portal.class));
        assertThrows(IllegalStateException.class,()->p.travelMalaysia(START,TOWN,0,42000));
        state(START,42000,PORT);
    }

    @Test void ticketAndLocalTravelShareReentryGuard() {
        doAnswer(call -> {
            assertEquals(20000,p.getMeso());
            assertEquals(-1,p.peekSavedLocation("WORLDTOUR"));
            assertFalse(p.travelMalaysia(START,TOWN,0,42000));
            assertFalse(p.travelWorldTour(START,TOWN,4,p.worldTourFare(TOWN),false));
            current = fields.get(TOWN);
            return null;
        }).when(p).changeMap(eq(fields.get(TOWN)),any(Portal.class));
        assertTrue(p.travelMalaysia(START,TOWN,0,42000));
        state(TOWN,20000,START);
    }

    @Test void graalRunsBothNpcFilesAgainstRealCharacterMethods() throws Exception {
        try (var sm = mockStatic(ServerManager.class)) {
            var ctx = mock(ApplicationContext.class);
            sm.when(ServerManager::getApplicationContext).thenReturn(ctx);
            for (var locale : List.of("scripts","scripts-zh-CN")) {
                p.setMeso(62000);
                ride(locale,0,1);
                state(TOWN,20000,START);
                ride(locale,0,1);
                state(LOCAL,10000,START);
                ride(locale,0,1);
                state(TOWN,0,START);
                ride(locale,1,0);
                state(START,0,-1);
                current = fields.get(TOWN);
                ride(locale,1,0);
                state(SHUTTLE,0,-1);
                current = fields.get(START);
            }
            assertEquals(10,transfers);
        }
    }

    private void ride(String locale, int selection, int type) throws Exception {
        var cm = mock(NPCConversationManager.class);
        when(cm.getPlayer()).thenReturn(p);
        when(cm.getMapId()).thenAnswer(a -> p.getMapId());
        when(cm.getMeso()).thenAnswer(a -> p.getMeso());
        when(cm.numberWithCommas(anyInt())).thenAnswer(a -> a.getArgument(0).toString());
        try (var js = GraalJSScriptEngine.create()) {
            var bindings = js.getBindings(ScriptContext.ENGINE_SCOPE);
            bindings.put("polyglot.js.allowHostAccess",true);
            bindings.put("polyglot.js.allowHostClassLookup",true);
            js.eval(Files.readString(Path.of(locale,"npc/9201135.js")));
            js.put("cm",cm);
            js.eval("start();action(1,4,"+selection+");action(1,"+type+",0);action(1,"+type+",0)");
        }
        verify(cm).dispose();
        verify(cm,never()).sendOk(anyString());
    }
}
