package org.gms.server.setitem;

import org.gms.dao.entity.SetItemDO;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class EquipmentSetCorrectionsTest {
    private static SetItemDO goddess() {
        return SetItemDO.builder().setId(2).setName("永恒三件套").enabled(1).completeCount(2)
                .itemIds("1082232, 1072455")
                .tiersJson("{\"tiers\":[{\"count\":2,\"stats\":{\"str\":3,\"dex\":3,\"int\":3,\"luk\":3}}]}")
                .build();
    }

    @Test
    void separatesHistoricalPairAndAppliesOnlyTheThirdPiece() throws IOException {
        var old = goddess();
        var rows = EquipmentSetCorrections.resolve(List.of(old));
        assertEquals(2, EquipmentSetCorrections.resolve(rows).size());
        assertEquals("永恒三件套", old.getSetName());
        var catalog = SetCatalog.read(rows);
        var nativeSet = catalog.definitions().get(catalog.items().get(1032031));
        var pair = catalog.definitions().get(catalog.items().get(1072455));
        assertNotEquals(nativeSet.setId, pair.setId);
        assertNotEquals(nativeSet.setName, pair.setName);
        assertEquals(3, SetItemManager.bonusFor(pair, 2).str);
        assertEquals(Set.of(1122012, 1032031, 1102172), nativeSet.itemIds);
        assertEquals(3, nativeSet.requiredParts());
        for (int i = 0; i < 3; i++) assertNull(SetItemManager.bonusFor(nativeSet, i));
        var b = SetItemManager.bonusFor(nativeSet, 3);
        assertArrayEquals(new int[]{50,50,50,50,25,50,100,100,100,100},
                new int[]{b.str,b.dex,b.int_,b.luk,b.pad,b.mad,b.pdd,b.mdd,b.mhp,b.mmp});
    }

    @Test
    void explicitReservationsChangesAndDisablingWin() throws IOException {
        var row = goddess();
        row.setEnabled(0);
        assertEquals(List.of(row), EquipmentSetCorrections.resolve(List.of(row)));
        row.setEnabled(1);
        row.setSetName("custom");
        assertEquals(List.of(row), EquipmentSetCorrections.resolve(List.of(row)));
        var other = SetItemDO.builder().setId(12345).enabled(0).itemIds("1122012").build();
        assertEquals(2, EquipmentSetCorrections.resolve(List.of(goddess(), other)).size());
        other.setItemIds("1111111");
        other.setSetId(EquipmentSetCorrections.NATIVE_BASE + 2);
        assertEquals(2, EquipmentSetCorrections.resolve(List.of(goddess(), other)).size());
        assertTrue(EquipmentSetCorrections.resolve(List.of()).isEmpty());
    }

    @Test
    void ducalPairKeepsItsMembersRegardlessOfRowOrder() throws IOException {
        var a = SetItemDO.builder().setId(76).setName("公爵饰品套装").completeCount(3).sortOrder(1)
                .itemIds("1152081,1152083,1112714,1112715,1132143").build();
        var b = SetItemDO.builder().setId(79).setName("利益公爵饰品套装").completeCount(2)
                .sortOrder(2).itemIds("1152083,1112715").build();
        for (var rows : List.of(List.of(a, b), List.of(b, a))) {
            var catalog = SetCatalog.read(EquipmentSetCorrections.resolve(rows));
            assertEquals(Set.of(1152081,1112714,1132143), catalog.definitions().get(76).itemIds);
            assertEquals(Set.of(1152083,1112715), catalog.definitions().get(79).itemIds);
        }
        b.setEnabled(0);
        var catalog = SetCatalog.read(EquipmentSetCorrections.resolve(List.of(a,b)));
        assertFalse(catalog.items().containsKey(1152083));
        assertFalse(catalog.items().containsKey(1112715));
    }
}
