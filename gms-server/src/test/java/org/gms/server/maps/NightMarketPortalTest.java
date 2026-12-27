package org.gms.server.maps;

import com.oracle.truffle.js.scriptengine.GraalJSScriptEngine;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.scripting.portal.PortalPlayerInteraction;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import javax.script.ScriptContext;
import java.awt.Point;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class NightMarketPortalTest {
    private static final int STREET = 741000000, FM = 910000000;
    private Character p;
    private MapleMap street, fm, current;
    private GenericPortal enter, back;
    private boolean block;

    @BeforeEach void setup() {
        p = spy(Character.getDefault(mock(Client.class)));
        current = street = mock(MapleMap.class);
        fm = mock(MapleMap.class);
        when(street.getId()).thenReturn(STREET);
        when(fm.getId()).thenReturn(FM);
        doReturn(street).when(p).getWarpMap(STREET);
        doReturn(fm).when(p).getWarpMap(FM);
        enter = door(street,8,17,"market00","marketTW");
        back = door(fm,7,34,"out00","market00");
        doAnswer(x -> current).when(p).getMap();
        doAnswer(x -> current.getId()).when(p).getMapId();
        doReturn(true).when(p).isLoggedInWorld();
        doReturn(false).when(p).isChangingMaps();
        doAnswer(x -> {
            MapleMap target = x.getArgument(0);
            Portal landing = x.getArgument(1);
            assertSame(target.getPortal(landing.getId()),landing);
            assertFalse(p.crossNightMarket(current == street ? enter : back));
            if (!block) current = target;
            return null;
        }).when(p).changeMap(any(MapleMap.class),any(Portal.class));
    }

    private GenericPortal door(MapleMap map, int type, int slot, String name, String script) {
        var portal = new GenericPortal(type);
        portal.setId(slot);
        portal.setName(name);
        portal.setPosition(new Point(4,8));
        portal.setScriptName(script);
        when(map.getPortal(slot)).thenReturn(portal);
        when(map.getPortal(name)).thenReturn(portal);
        return portal;
    }

    @Test void wrongDoorAndFailedTravelPreserveReturnStateUntilSuccessfulWarp() {
        assertFalse(p.crossNightMarket(back));
        back.setPortalStatus(false);
        assertFalse(p.crossNightMarket(enter));
        back.setPortalStatus(true);
        block = true;
        assertFalse(p.crossNightMarket(enter));
        assertEquals(-1,p.peekSavedLocation("FREE_MARKET"));
        block = false;
        assertTrue(p.crossNightMarket(enter));
        assertSame(fm,current);
        block = true;
        assertFalse(p.crossNightMarket(back));
        assertEquals(STREET,p.peekSavedLocation("FREE_MARKET"));
        block = false;
        assertTrue(p.crossNightMarket(back));
        assertSame(street,current);
        assertEquals(-1,p.peekSavedLocation("FREE_MARKET"));
        assertEquals(-1,p.peekSavedLocation("WORLDTOUR"));
    }

    @Test void bothLocalizedReturnScriptsUseTheExactDoor() throws Exception {
        for (String locale : new String[]{"scripts","scripts-zh-CN"}) {
            run("scripts","marketTW",enter);
            assertEquals(STREET,p.peekSavedLocation("FREE_MARKET"));
            run(locale,"market00",back);
            assertEquals(-1,p.peekSavedLocation("FREE_MARKET"));
        }
        verify(p,times(2)).changeMap(fm,back);
        verify(p,times(2)).changeMap(street,enter);
    }

    private void run(String locale, String script, Portal door) throws Exception {
        var pi = mock(PortalPlayerInteraction.class);
        when(pi.getPlayer()).thenReturn(p);
        when(pi.getPortal()).thenReturn(door);
        int id = current.getId();
        when(pi.getMapId()).thenReturn(id);
        try (var js = GraalJSScriptEngine.create()) {
            js.getBindings(ScriptContext.ENGINE_SCOPE).put("polyglot.js.allowHostAccess",true);
            js.put("pi",pi);
            js.eval(Files.readString(Path.of(locale,"portal",script+".js")));
            assertEquals(true,js.eval("enter(pi)"));
            verify(pi).playPortalSound();
        }
    }
}
