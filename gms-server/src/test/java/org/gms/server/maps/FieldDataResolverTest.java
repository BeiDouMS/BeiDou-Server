package org.gms.server.maps;

import org.gms.provider.Data;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FieldDataResolverTest {
    private final Map<String, Data> files = new HashMap<>();
    private static Data node(Object value) {
        Data data = mock(Data.class);
        when(data.getData()).thenReturn(value);
        return data;
    }

    private Data field(String path, Object link) {
        Data map = node(null), info = node(null);
        when(map.getChildByPath("info")).thenReturn(info);
        Data next = link == null ? null : node(link);
        when(info.getChildByPath("link")).thenReturn(next);
        files.put(path, map);
        return map;
    }

    @Test void prefersOriginalAndPadsShortIds() {
        field("000000065.img", null);
        Data expected = field("Map/Map0/000000065.img", null);
        assertSame(expected, FieldDataResolver.resolve(65, files::get).scene());
        assertThrows(IllegalStateException.class, () -> FieldDataResolver.resolve(-1, files::get));
    }

    @Test void followsMixedLayoutLinksWithoutChangingEntryRules() {
        Data source = field("105300303.img", 350160200);
        field("Map/Map3/350160200.img", "350160240");
        Data end = field("350160240.img", null);
        var result = FieldDataResolver.resolve(105300303, files::get);
        assertSame(source.getChildByPath("info"), result.info());
        assertSame(end, result.scene());
        assertFalse(FieldDataResolver.children(end, "life").iterator().hasNext());
    }

    @Test void rootLevelLinksResolveWithoutChangingTheInstanceId() {
        Data source = field("703000002.img", null);
        Data link = node("703000001");
        when(source.getChildByPath("link")).thenReturn(link);
        Data base = field("703000001.img", null);
        var loaded = FieldDataResolver.resolve(703000002, files::get);
        assertSame(base, loaded.scene());
        assertSame(source.getChildByPath("info"), loaded.info());
    }

    @Test void selfReferencingSceneRequiresItsOwnGeometryAndPortals() {
        Data scene = field("703200600.img", "703200600");
        field("703200601.img", "703200600");
        Data group = node(null);
        when(group.iterator()).thenAnswer(a -> java.util.List.of(scene).iterator());
        when(scene.getChildByPath("foothold")).thenReturn(group);
        assertThrows(IllegalStateException.class, () -> FieldDataResolver.resolve(703200601, files::get));
        when(scene.getChildByPath("portal")).thenReturn(group);
        assertSame(scene, FieldDataResolver.resolve(703200601, files::get).scene());
    }

    @Test void rejectsBrokenTargetsAndCycles() {
        for (String invalid : new String[]{"-1","2","abc","0000000001","1"}) {
            field("000000001.img", invalid);
            assertThrows(IllegalStateException.class, () -> FieldDataResolver.resolve(1, files::get));
        }
    }

    @Test void acceptsIntegralAndFloatingRates() {
        assertEquals(2f, FieldDataResolver.decimal(node(2), 0));
        assertEquals(1.75f, FieldDataResolver.decimal(node("1.75"), 0));
        assertEquals(1f, FieldDataResolver.decimal(node(Float.NaN), 1));
    }
}
