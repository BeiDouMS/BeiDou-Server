package org.gms.server.maps;

import com.oracle.truffle.js.scriptengine.GraalJSScriptEngine;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.scripting.event.EventInstanceManager;
import org.gms.scripting.event.EventManager;
import org.gms.scripting.portal.PortalPlayerInteraction;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import javax.script.ScriptContext;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class BalrogExitTest {
    private final Character p = mock(Character.class);
    private final Client c = mock(Client.class);
    private final PortalPlayerInteraction pi = mock(PortalPlayerInteraction.class);
    private final MapleMap room = mock(MapleMap.class);
    private final EventInstanceManager event = mock(EventInstanceManager.class);
    private final EventManager manager = mock(EventManager.class);
    private final Map<String,Object> state = new HashMap<>();
    private int field = 105100301;
    private int actor = 8;
    private boolean hold;

    @BeforeEach void setup() {
        var gate = new GenericPortal(7);
        gate.setName("out99");
        gate.setScriptName("balog_end");
        gate.setId(2);
        when(pi.getPlayer()).thenReturn(p);
        when(pi.getPortal()).thenReturn(gate);
        when(room.getPortal(2)).thenReturn(gate);
        when(room.getId()).thenAnswer(x -> field);
        when(room.getEventInstance()).thenReturn(event);
        when(p.getEventInstance()).thenReturn(event);
        when(p.getMap()).thenReturn(room);
        when(p.getId()).thenAnswer(x -> actor);
        when(p.getMapId()).thenAnswer(x -> field);
        when(p.isAlive()).thenReturn(true);
        when(p.isLoggedInWorld()).thenReturn(true);
        when(p.getClient()).thenReturn(c);
        when(c.getPlayer()).thenReturn(p);
        when(event.isEventCleared()).thenReturn(true);
        when(event.getEm()).thenReturn(manager);
        when(manager.getName()).thenReturn("BalrogBattle");
        when(event.getPlayerById(anyInt())).thenReturn(p);
        when(event.getIntProperty("admitted_8")).thenReturn(1);
        when(event.getIntProperty("admitted_9")).thenReturn(1);
        when(event.getIntProperty("victoryClaimed")).thenReturn(1);
        when(event.getObjectProperty(anyString())).thenAnswer(x -> state.get(x.getArgument(0)));
        doAnswer(x -> state.put(x.getArgument(0),x.getArgument(1)))
                .when(event).setObjectProperty(anyString(),any());
        doAnswer(x -> { if (!hold) field = 105100100; return null; }).when(pi).warp(105100100,0);
    }

    @Test void mustHaveClearedTheMatchingInstanceAndPersonallyEntered() {
        try (var grant = mockStatic(InventoryManipulator.class)) {
            field = 105100300;
            assertFalse(enter());
            field = 105100401;
            assertFalse(enter());
            field = 105100301;
            when(event.isEventCleared()).thenReturn(false);
            assertFalse(enter());
            when(event.isEventCleared()).thenReturn(true);
            actor = 10;
            assertFalse(enter());
            actor = 8;
            when(event.getIntProperty("victoryClaimed")).thenReturn(0);
            assertFalse(enter());
            when(event.getIntProperty("victoryClaimed")).thenReturn(1);
            when(event.getPlayerById(8)).thenReturn(null);
            assertFalse(enter());
            grant.verifyNoInteractions();
            verify(pi,never()).warp(anyInt(),anyInt());
        }
    }

    @Test void unaffiliatedVisitorsMayOnlyLeave() {
        when(p.getEventInstance()).thenReturn(null);
        assertFalse(enter());
        when(room.getEventInstance()).thenReturn(null);
        try (var grant = mockStatic(InventoryManipulator.class)) {
            assertTrue(enter());
            assertEquals(105100100,field);
            grant.verifyNoInteractions();
        }
    }

    @Test void concurrentCallbackFailedWarpAndSecondParticipant() {
        try (var grant = mockStatic(InventoryManipulator.class)) {
            grant.when(() -> InventoryManipulator.addDefaultGrant(c,4001261,(short)1))
                    .thenAnswer(x -> { assertFalse(enter()); return true; });
            hold = true;
            assertFalse(enter());
            hold = false;
            assertTrue(enter());
            grant.verify(() -> InventoryManipulator.addDefaultGrant(c,4001261,(short)1),times(1));
            actor = 9;
            field = 105100301;
            assertTrue(enter());
            grant.verify(() -> InventoryManipulator.addDefaultGrant(c,4001261,(short)1),times(2));
        }
    }

    @Test void bothScriptsRetryAfterFullEtcBag() throws Exception {
        for (var locale : new String[]{"scripts","scripts-zh-CN"}) {
            boolean zh = locale.endsWith("CN");
            field = zh ? 105100401 : 105100301;
            when(manager.getName()).thenReturn(zh ? "BalrogBattle_Easy" : "BalrogBattle");
            state.clear();
            try (var grant = mockStatic(InventoryManipulator.class);
                 var js = GraalJSScriptEngine.create()) {
                grant.when(() -> InventoryManipulator.addDefaultGrant(c,4001261,(short)1)).thenReturn(false,true);
                var b = js.getBindings(ScriptContext.ENGINE_SCOPE);
                b.put("polyglot.js.allowHostAccess",true);
                b.put("polyglot.js.allowHostClassLookup",true);
                js.put("pi",pi);
                js.eval(Files.readString(Path.of(locale,"portal/balog_end.js")));
                assertEquals(false,js.eval("enter(pi)"));
                verify(pi).playerMessage(eq(5),contains(zh ? "其他栏" : "ETC"));
                assertEquals(true,js.eval("enter(pi)"));
                assertEquals(105100100,field);
                assertEquals(false,js.eval("enter(pi)"));
                grant.verify(() -> InventoryManipulator.addDefaultGrant(c,4001261,(short)1),times(2));
            }
        }
    }

    @Test void failedNotificationAfterInventoryChangeDoesNotDuplicateToken() {
        try (var grant = mockStatic(InventoryManipulator.class)) {
            when(p.getItemQuantity(4001261, false)).thenReturn(1, 2);
            grant.when(() -> InventoryManipulator.addDefaultGrant(c,4001261,(short)1))
                    .thenThrow(new IllegalStateException("notification failed after grant"));
            assertThrows(IllegalStateException.class, this::enter);
            assertEquals(105100301, field);
            assertTrue(enter());
            assertEquals(105100100, field);
            grant.verify(() -> InventoryManipulator.addDefaultGrant(c,4001261,(short)1),times(1));
        }
    }

    @Test void failedGrantWithoutItemCanBeRetried() {
        try (var grant = mockStatic(InventoryManipulator.class)) {
            when(p.getItemQuantity(4001261, false)).thenReturn(1);
            grant.when(() -> InventoryManipulator.addDefaultGrant(c,4001261,(short)1))
                    .thenThrow(new IllegalStateException("inventory unchanged")).thenReturn(true);
            assertThrows(IllegalStateException.class, this::enter);
            assertEquals(105100301, field);
            assertTrue(enter());
            grant.verify(() -> InventoryManipulator.addDefaultGrant(c,4001261,(short)1),times(2));
        }
    }

    private boolean enter() {
        return BalrogExit.enter(pi,"full");
    }
}
