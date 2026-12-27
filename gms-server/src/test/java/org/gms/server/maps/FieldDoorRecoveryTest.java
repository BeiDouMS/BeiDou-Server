package org.gms.server.maps;

import org.gms.provider.Data;
import org.junit.jupiter.api.Test;
import java.awt.Point;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class FieldDoorRecoveryTest {
    private final Map<String, Data> files = new HashMap<>();
    private final GenericPortal exit = new GenericPortal(2);
    private final Data scene = mock(Data.class), back = mock(Data.class), doors = mock(Data.class);

    private Data value(Object value) {
        var node = mock(Data.class);
        when(node.getData()).thenReturn(value);
        return node;
    }

    private void setup() {
        exit.setName("st01"); exit.setTarget("st00"); exit.setTargetMapId(18104);
        exit.setPosition(new Point(-2199,319)); exit.setId(5);
        files.put("Map/Map0/000018110.img",scene);
        doReturn(value(null)).when(scene).getChildByPath("info");
        doReturn(doors).when(scene).getChildByPath("portal");
        doReturn(doors).when(scene).getChildByPath("foothold");
        when(doors.iterator()).thenAnswer(x -> List.of(back).iterator());
        when(back.getName()).thenReturn("1");
        doReturn(value("st00")).when(back).getChildByPath("pn");
        doReturn(value("st01")).when(back).getChildByPath("tn");
        doReturn(value(18100)).when(back).getChildByPath("tm");
        doReturn(value(2)).when(back).getChildByPath("pt");
        doReturn(value(-812)).when(back).getChildByPath("x");
        doReturn(value(-118)).when(back).getChildByPath("y");
    }

    private int target() {
        FieldDoorRecovery.restore(18100,exit,files::get);
        return exit.getTargetMapId();
    }

    @Test void onlyWhenOriginalAbsentFromBothLayouts() {
        setup();
        for (var path : List.of("Map/Map0/000018104.img","000018104.img")) {
            files.put(path, scene);
            assertEquals(18104, target());
            files.remove(path);
        }
        assertEquals(18110, target());
    }

    @Test void rejectAmbiguousRenamedMissingOrScriptedReturn() {
        setup();
        when(doors.iterator()).thenAnswer(x -> List.of(back,back).iterator());
        assertEquals(18104, target());
        when(doors.iterator()).thenAnswer(x -> List.of(back).iterator());
        doReturn(value("quest")).when(back).getChildByPath("script");
        assertEquals(18104, target());
        doReturn(null).when(back).getChildByPath("script");
        doReturn(value("new")).when(back).getChildByPath("tn");
        assertEquals(18104, target());
        files.clear();
        assertEquals(18104, target());
    }

    @Test void noRecoveryForOtherRequests() {
        setup();
        FieldDoorRecovery.restore(18998,exit,files::get);
        assertEquals(18104, exit.getTargetMapId());
        exit.setId(6);
        assertEquals(18104, target());
        exit.setId(5);
        exit.setPortalStatus(false);
        assertEquals(18104, target());
        exit.setPortalStatus(true);
        exit.setScriptName("gate");
        assertEquals(18104, target());
    }
}
