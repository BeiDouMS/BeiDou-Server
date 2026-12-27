package org.gms.server.setitem;

import org.gms.dao.entity.SetItemDO;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PetSetCatalogTest {
    @Test
    void everyTemplateHasOnePartAndKnownExactTiersNeverStack() throws IOException {
        SetCatalog catalog = SetCatalog.read(List.of());
        Set<Integer> templates = new HashSet<>();
        for (SetDefinition def : catalog.definitions().values()) {
            assertEquals(def.setId != 512 && def.setId != 743, def.exactTier);
            assertFalse(def.fromDb);
            assertTrue(def.itemIds.stream().map(def::partOf).distinct().count() <= def.completeCount);
            for (int itemId : def.itemIds) {
                assertTrue(templates.add(itemId), Integer.toString(itemId));
                assertEquals(def.setId, catalog.items().get(itemId));
            }
            assertNull(SetItemManager.bonusFor(def, 0));
            if (!def.exactTier) continue;
            for (int count = 1; count <= def.completeCount; count++) {
                SetBonus tier = def.tiers.get(count);
                SetBonus bonus = SetItemManager.bonusFor(def, count);
                if (tier == null) {
                    assertNull(bonus);
                } else {
                    assertEquals(tier.pad, bonus.pad);
                    assertEquals(tier.mad, bonus.mad);
                    assertTrue(bonus.skillLevels.isEmpty());
                    assertTrue(bonus.skillMods.isEmpty());
                }
            }
            assertNull(SetItemManager.bonusFor(def, def.completeCount + 1));
        }
        assertEquals(catalog.items().keySet(), templates);
        assertEquals(183, catalog.definitions().size());
        assertEquals(514, templates.size());
    }

    @Test
    void literalOperator102SurvivesAndOnlyKnownLegacyRowsCanUseTheCompatibilityId() throws IOException {
        var legacy = SetItemDO.builder().setId(102).enabled(1).completeCount(3)
                .itemIds("5000236,5000234,5000235").build();
        SetCatalog builtIn = SetCatalog.read(List.of());
        assertEquals(102, builtIn.items().get(5000228));
        assertFalse(builtIn.definitions().containsKey(2820102));

        SetCatalog both = SetCatalog.read(List.of(legacy));
        assertTrue(both.definitions().get(102).fromDb);
        assertEquals(102, both.items().get(5000235));
        assertEquals(2820102, both.items().get(5000228));
        assertEquals(7, SetItemManager.bonusFor(both.definitions().get(2820102), 3).pad);

        var conflict = SetItemDO.builder().setId(2820102).enabled(1).itemIds("5002177").build();
        assertFalse(SetCatalog.read(List.of(legacy, conflict)).items().containsKey(5000228));
        conflict.setSetId(90002);
        conflict.setItemIds("5000229");
        assertFalse(SetCatalog.read(List.of(legacy, conflict)).items().containsKey(5000228));
        legacy.setEnabled(0);
        assertFalse(SetCatalog.read(List.of(legacy)).items().containsKey(5000228));
        legacy.setEnabled(1);
        legacy.setItemIds("5000234,5000235,5000229");
        assertFalse(SetCatalog.read(List.of(legacy)).items().containsKey(5000228));
    }

    @Test
    void ridingSkillsMissingTemplatesAndUnverifiedThirdRanksDoNotCreateAdditionalStats() throws IOException {
        var catalog = SetCatalog.read(List.of());
        for (int excluded : List.of(40, 63, 66, 252, 920, 1111, 1127, 1135)) {
            assertFalse(catalog.definitions().containsKey(excluded));
        }
        for (int id : List.of(512, 743)) {
            var def = catalog.definitions().get(id);
            assertFalse(def.tiers.containsKey(3));
            assertEquals(3, SetItemManager.bonusFor(def, 1).pad);
            assertEquals(5, SetItemManager.bonusFor(def, 2).pad);
            assertEquals(5, SetItemManager.bonusFor(def, 3).mad);
        }
        assertEquals(4, catalog.definitions().get(512).completeCount);
        for (int id : List.of(133, 135, 643, 645, 834)) {
            var def = catalog.definitions().get(id);
            assertEquals(3, def.completeCount);
            assertEquals(1, def.itemIds.stream().map(def::partOf).distinct().count());
            assertEquals(3, def.tiers.size());
        }
    }

    @Test
    void aDisabledOperatorMemberBlocksThatFamilyAlone() throws IOException {
        var row = SetItemDO.builder().setId(90001).enabled(0).itemIds("5002198").completeCount(1).build();
        var catalog = SetCatalog.read(List.of(row));
        assertFalse(catalog.definitions().containsKey(812));
        assertTrue(catalog.definitions().containsKey(813));
        for (int item : Set.of(5002197, 5002198, 5002199)) assertFalse(catalog.items().containsKey(item));
    }
}
