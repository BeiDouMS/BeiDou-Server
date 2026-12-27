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
    void expandedSetsHaveOneOwnerPerTemplateAndOnlyVerifiedRanks() throws IOException {
        var base = SetCatalog.read(List.of());
        var all = SetCatalog.read(List.of(), id -> true);
        int groups = 0, members = 0, known = 0;
        Set<Integer> lunar = new HashSet<>();
        for (var d : all.definitions().values()) {
            if (base.definitions().containsKey(d.setId) || !d.ridePreview.isEmpty()) continue;
            ++groups;
            members += d.itemIds.size();
            if (d.lunarGroup > 0) assertTrue(lunar.add(d.lunarGroup));
            for (int pet : d.itemIds) {
                assertFalse(base.items().containsKey(pet));
                assertEquals(d.setId, all.items().get(pet));
            }
            assertFalse(d.setName.isBlank());
            assertEquals(3, d.requiredParts());
            if (d.setId == 1111) {
                assertTrue(d.tiers.isEmpty());
                assertNull(SetItemManager.bonusFor(d, 3));
                continue;
            }
            boolean limited = Set.of(1023, 1027, 1029, 1039, 1042, 1051).contains(d.setId);
            assertEquals(!limited, d.exactTier);
            assertEquals(limited || d.setId == 1078 ? 1 : 3, d.tiers.size());
            known += d.tiers.size();
            for (int count = 1; count <= Math.min(d.itemIds.size(), 3); count++) {
                var b = SetItemManager.bonusFor(d, count);
                assertEquals(limited ? 3 : d.tiers.get(count).pad, b.pad);
                assertEquals(b.pad, b.mad);
                assertTrue(b.skillLevels.isEmpty() && b.skillMods.isEmpty());
            }
        }
        assertEquals(87, groups);
        assertEquals(263, members);
        assertEquals(244, known);
        assertEquals(15, lunar.size());
        for (int i = 17; i <= 31; ++i) assertTrue(lunar.contains(i));
        assertEquals(5, SetItemManager.bonusFor(all.definitions().get(1078), 1).pad);
        assertEquals(5, SetItemManager.bonusFor(all.definitions().get(973), 3).pad);
    }

    @Test
    void incompleteInstallAndOperatorReservationsSkipTheWholeGroup() throws IOException {
        var disabled = SetItemDO.builder().setId(920).enabled(0).build();
        var occupied = SetItemDO.builder().setId(90002).itemIds("5002828").enabled(0).build();
        var catalog = SetCatalog.read(List.of(disabled, occupied), id -> id != 5002889);
        assertFalse(catalog.definitions().get(920).enabled);
        assertFalse(catalog.definitions().containsKey(1127));
        assertFalse(catalog.definitions().containsKey(1135));
        for (int id : List.of(5002528, 5002831, 5002884)) assertFalse(catalog.items().containsKey(id));
        assertTrue(catalog.definitions().containsKey(921));
    }

    @Test
    void fourRidesArePreviewsOnlyAndRespectInstalledTemplatesAndOperatorSettings() throws IOException {
        var all = SetCatalog.read(List.of(), id -> true);
        assertEquals(4, all.definitions().values().stream().filter(d -> !d.ridePreview.isEmpty()).count());
        for (int id : List.of(40, 63, 66, 252)) {
            var ride = all.definitions().get(id);
            assertTrue(ride.tiers.isEmpty());
            assertNull(SetItemManager.bonusFor(ride, 3));
            assertEquals(3, ride.itemIds.stream().map(ride::partOf).distinct().count());
        }
        assertEquals(80001037, all.definitions().get(40).ridePreview.get(2));
        assertEquals(80001039, all.definitions().get(40).ridePreview.get(3));
        assertEquals(80001124, all.definitions().get(63).ridePreview.get(3));
        assertEquals(80001131, all.definitions().get(66).ridePreview.get(3));
        assertEquals(80001260, all.definitions().get(252).ridePreview.get(3));
        assertFalse(SetCatalog.read(List.of(), id -> id != 5000289).definitions().containsKey(252));

        var row = SetItemDO.builder().setId(40).enabled(1).completeCount(3)
                .itemIds("5000084,5000089,5000090,5000091,5000092,5000093").tiersJson("""
                {"tiers":[{"count":2,"enabled":false,"activeSkills":[{"skillId":80001037,"level":1}]},
                          {"count":3,"activeSkills":[{"skillId":80001039,"level":1}]}]}
                """).build();
        var configured = SetCatalog.read(List.of(row), id -> true).definitions().get(40);
        assertFalse(configured.ridePreview.containsKey(2));
        assertEquals(80001039, configured.ridePreview.get(3));
        assertTrue(SetItemManager.bonusFor(configured, 3).isEmpty());
        assertTrue(SetCatalog.read(List.of(row), id -> id != 5000093).definitions().get(40).ridePreview.isEmpty());
        row.setTiersJson(row.getTiersJson().replace("80001039", "80001037"));
        assertTrue(SetCatalog.read(List.of(row), id -> true).definitions().get(40).ridePreview.isEmpty());
        row.setEnabled(0);
        var stopped = SetCatalog.read(List.of(row), id -> true);
        assertFalse(stopped.items().containsKey(5000084));
        assertTrue(stopped.definitions().get(40).ridePreview.isEmpty());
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
