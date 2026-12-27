package org.gms.server.maps;

import com.oracle.truffle.js.scriptengine.GraalJSScriptEngine;
import org.gms.client.Character;
import org.gms.manager.ServerManager;
import org.junit.jupiter.api.BeforeAll;
import org.springframework.context.ApplicationContext;
import org.gms.scripting.npc.NPCConversationManager;
import org.gms.scripting.portal.PortalPlayerInteraction;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import javax.script.ScriptContext;
import java.awt.Point;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class TownTravelDialogTest {
    @BeforeAll static void scriptContext() throws Exception {
        try (var manager = mockStatic(ServerManager.class)) {
            var context = mock(ApplicationContext.class);
            manager.when(ServerManager::getApplicationContext).thenReturn(context);
            Class.forName(NPCConversationManager.class.getName());
        }
    }

    private Character p;
    private NPCConversationManager cm;
    private MapleMap from, to;
    private GenericPortal gate;

    @BeforeEach void setup() {
        p = mock(Character.class);
        cm = mock(NPCConversationManager.class);
        from = mock(MapleMap.class);
        to = mock(MapleMap.class);
        when(cm.getNpc()).thenReturn(9010113);
        when(cm.getPlayer()).thenReturn(p);
        when(from.getId()).thenReturn(741000000);
        when(from.containsNPC(9010113)).thenReturn(true);
        when(from.isTown()).thenReturn(true);
        when(p.getMap()).thenReturn(from);
        when(p.getMapId()).thenReturn(741000000);
        when(p.isAlive()).thenReturn(true);
        when(p.isLoggedInWorld()).thenReturn(true);
        when(p.getLevel()).thenReturn(260);
        when(p.getWarpMap(100000000)).thenReturn(to);
        when(to.getId()).thenReturn(100000000);
        when(to.isTown()).thenReturn(true);
        gate = new GenericPortal(0);
        gate.setName("sp");
        gate.setPosition(new Point(-1,3));
        gate.setId(0);
        when(to.getPortal(0)).thenReturn(gate);
    }

    @Test void realGuidesRequireMatchingPageAndConfirmation() throws Exception {
        for (int guide : List.of(9010113,2230212)) {
            int source = guide == 9010113 ? 410007520 : 241020110;
            when(from.getId()).thenReturn(source);
            when(p.getMapId()).thenReturn(source);
            when(cm.getNpc()).thenReturn(guide);
            when(from.containsNPC(guide)).thenReturn(true);
            try (var js = GraalJSScriptEngine.create(); var manager = mockStatic(ServerManager.class)) {
                var context = mock(ApplicationContext.class);
                when(context.getBean("messageSource", org.springframework.context.MessageSource.class))
                        .thenReturn(new org.gms.config.I18nConfig().messageSource());
                manager.when(ServerManager::getApplicationContext).thenReturn(context);
                var b = js.getBindings(ScriptContext.ENGINE_SCOPE);
                b.put("polyglot.js.allowHostAccess",true);
                b.put("polyglot.js.allowHostClassLookup",true);
                js.put("cm",cm);
                js.eval(Files.readString(Path.of("scripts/npc/"+guide+".js")));
                js.eval("start();action(1,4,601);action(1,4,600);action(1,4,0)");
                verify(cm,times(2)).sendSimple(contains("#L0##m100000000#"));
                verify(cm).sendSimple(contains("#L600#"));
                verify(cm).sendYesNo(contains("#m100000000#"));
                verify(p,never()).changeMap(any(MapleMap.class),any(Portal.class));
                js.eval("action(1,1,0);action(1,1,0)");
                verify(p).changeMap(to,gate);
                verify(cm).dispose();
            }
            clearInvocations(p,cm);
        }
    }

    @Test void directIdsWrongPagesCancelAndStalePlayersNeverWarp() {
        for (int forged : List.of(-1,5,600,100000000)) {
            var dialog = TownTravelDialog.open(cm);
            dialog.answer(1,4,forged);
            dialog.answer(1,1,0);
        }
        verify(cm,never()).sendYesNo(anyString());
        var dialog = TownTravelDialog.open(cm);
        dialog.answer(1,4,0);
        dialog.answer(0,1,0);
        dialog.answer(1,1,0);
        dialog = TownTravelDialog.open(cm);
        dialog.answer(1,4,0);
        when(p.getMap()).thenReturn(to);
        dialog.answer(1,1,0);
        verify(p,never()).changeMap(any(MapleMap.class),any(Portal.class));
    }

    @Test void templeUsesTheNeutralSecondSpawnAndRechecksVisit() {
        when(p.getLastVisitedMapIds()).thenReturn(List.of(270000000));
        when(p.getWarpMap(270000000)).thenReturn(to);
        when(to.getId()).thenReturn(270000000);
        gate.setId(1);
        when(to.getPortal(1)).thenReturn(gate);
        for (boolean stale : List.of(true,false)) {
            var menu = TownTravelDialog.open(cm);
            for (int i=0;i<3;i++) menu.answer(1,4,601);
            menu.answer(1,4,15);
            if (stale) when(p.getLastVisitedMapIds()).thenReturn(List.of());
            menu.answer(1,1,0);
            if (stale) verify(p,never()).changeMap(to,gate);
            when(p.getLastVisitedMapIds()).thenReturn(List.of(270000000));
        }
        verify(p).changeMap(to,gate);
        verify(to,never()).getPortal(0);
    }

    @Test void recordedTownsStillRequireLevelAndDisabledSpawnsFailClosed() {
        when(p.getLastVisitedMapIds()).thenReturn(List.of(410007600));
        var menu = TownTravelDialog.open(cm);
        menu.answer(1,4,601);
        menu.answer(1,4,601);
        menu.answer(1,4,601);
        verify(cm,never()).sendSimple(contains("410007600"));
        gate.setScriptName("go_futuredoor");
        menu = TownTravelDialog.open(cm);
        menu.answer(1,4,0);
        menu.answer(1,1,0);
        when(from.containsNPC(9010113)).thenReturn(false);
        TownTravelDialog.open(cm);
        verify(cm,times(2)).sendOk(anyString());
        verify(p,never()).changeMap(any(MapleMap.class),any(Portal.class));
    }

    @Test void realPortalScriptsCheckBothDoorAndNpc() throws Exception {
        portal("pt_regionMove","pt_regionMove",741000000,9010113);
        portal("pt_regionMove","pt_regionMove",410007520,9010113);
        portal("talkToGate","goMaple",241020110,2230212);
        portal("TW_Town_Boss_in","TWtown_boss",741020100,9330028);
    }

    private void portal(String script, String name, int id, int npc) throws Exception {
        var pi = mock(PortalPlayerInteraction.class);
        when(pi.getMapId()).thenReturn(id);
        when(pi.getMap()).thenReturn(from);
        when(pi.getPortal()).thenReturn(gate);
        when(from.containsNPC(npc)).thenReturn(true);
        gate.setPortalStatus(true);
        gate.setName(name);
        try (var js = GraalJSScriptEngine.create()) {
            js.getBindings(ScriptContext.ENGINE_SCOPE).put("polyglot.js.allowHostAccess",true);
            js.put("pi",pi);
            js.eval(Files.readString(Path.of("scripts/portal/"+script+".js")));
            assertEquals(true,js.eval("enter(pi)"));
            gate.setPortalStatus(false);
            assertEquals(false,js.eval("enter(pi)"));
            gate.setPortalStatus(true);
            when(from.containsNPC(npc)).thenReturn(false);
            assertEquals(false,js.eval("enter(pi)"));
            verify(pi).openNpc(npc);
        }
    }
}
