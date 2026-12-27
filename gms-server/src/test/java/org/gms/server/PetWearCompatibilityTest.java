package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Pet;
import org.gms.provider.Data;
import org.gms.provider.DataProvider;
import org.gms.provider.DataProviderFactory;
import org.gms.provider.wz.WZFiles;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.Arrays;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class PetWearCompatibilityTest {
    @BeforeEach
    @AfterEach
    void clearCache() {
        EquipCompatibility.clearCache();
    }

    private static Data gear(String... names) {
        var children = Arrays.stream(names).map(name -> {
            var node = mock(Data.class);
            when(node.getName()).thenReturn(name);
            return node;
        }).toList();
        var root = mock(Data.class);
        when(root.getChildren()).thenReturn(children);
        return root;
    }

    private static Pet pet(int id) {
        var pet = mock(Pet.class);
        when(pet.isSummoned()).thenReturn(true);
        when(pet.getItemId()).thenReturn(id);
        return pet;
    }

    @Test
    void gearUsesFullIdsAndDoesNotCacheTransientReadFailures() {
        var provider = mock(DataProvider.class);
        var first = gear("info", "5002197", "5002198", "5002254", "5002255", "5002400", "5002401");
        var second = gear("info", "5002360");
        var odd = gear("info", "5000000", "5000024", "5000999", "1001234");
        var empty = gear("info");
        when(provider.getData("PetEquip/01802771.img")).thenReturn(first);
        when(provider.getData("PetEquip/01802900.img")).thenReturn(null, second);
        when(provider.getData("PetEquip/01802001.img")).thenReturn(odd);
        when(provider.getData("PetEquip/01802002.img")).thenReturn(empty);
        try (var factory = mockStatic(DataProviderFactory.class)) {
            factory.when(() -> DataProviderFactory.getDataProvider(WZFiles.CHARACTER)).thenReturn(provider);
            for (int id : new int[]{5002197, 5002198, 5002254, 5002255, 5002400, 5002401}) {
                assertTrue(EquipCompatibility.isPetEquipCompatible(1802771, id));
            }
            assertFalse(EquipCompatibility.isPetEquipCompatible(1802771, 5001197));
            assertFalse(EquipCompatibility.isPetEquipCompatible(1802771, 5000197));
            assertFalse(EquipCompatibility.isPetEquipCompatible(1802771, 5002360));
            verify(provider).getData("PetEquip/01802771.img");
            assertFalse(EquipCompatibility.isPetEquipCompatible(1802900, 5002360));
            assertTrue(EquipCompatibility.isPetEquipCompatible(1802900, 5002360));
            assertFalse(EquipCompatibility.isPetEquipCompatible(1802002, 5000000));
            assertTrue(EquipCompatibility.isPetEquipCompatible(1802001, 5000000));
            assertTrue(EquipCompatibility.isPetEquipCompatible(1802001, 5000999));
            assertFalse(EquipCompatibility.isPetEquipCompatible(1802001, 5000001));
            assertFalse(EquipCompatibility.isPetEquipCompatible(1802001, 5001024));
            assertFalse(EquipCompatibility.isPetEquipCompatible(1802001, 1001234));
        }
    }

    @Test
    void everyCategoryAndPetHasOnlyItsOwnCashSlot() {
        int[][] table = {
                {1802771, -114, -130, -138}, {1802100, -121, -131, -139},
                {1822000, -121, -131, -139}, {1832000, -129, -132, -140},
                {1812000, -123, -134, -142}, {1812001, -122, -133, -141},
                {1812002, -124}, {1812003, -125},
                {1812004, -126, -135, -143}, {1812005, -127, -136, -144},
                {1812006, -128, -137, -145}, {1812007, -146, -147, -148},
                {1812008}, {1002000}
        };
        for (int[] row : table) {
            for (int dst = -149; dst <= 1; dst++) {
                int index = -1;
                for (int i = 1; i < row.length; i++) {
                    if (row[i] == dst) index = i - 1;
                }
                assertEquals(index, EquipCompatibility.petWearIndex(row[0], dst), row[0] + "/" + dst);
            }
        }
    }

    @Test
    void wearChecksTheActualSummonedPetEvenForGmAndHidesMismatchesAfterShift() {
        var info = mock(ItemInformationProvider.class);
        var owner = mock(Character.class);
        var equipped = mock(Inventory.class);
        var gear = mock(Equip.class);
        var provider = mock(DataProvider.class);
        var supported = gear("info", "5002197");
        var first = pet(5002360);
        var second = pet(5002197);
        when(provider.getData("PetEquip/01802771.img")).thenReturn(supported);
        when(owner.getJob()).thenReturn(Job.BEGINNER);
        when(owner.getPet(0)).thenReturn(first);
        when(owner.getPet(1)).thenReturn(second);
        when(owner.getInventory(InventoryType.EQUIPPED)).thenReturn(equipped);
        when(gear.getItemId()).thenReturn(1802771);
        when(info.getEquipmentSlot(anyInt())).thenReturn("");
        when(info.isCash(anyInt())).thenReturn(true);
        when(info.getEquipStats(anyInt())).thenReturn(Map.of("reqDEX", 0, "reqSTR", 0, "reqLUK", 0, "reqINT", 0, "reqPOP", 0));
        when(info.canWearEquipment(eq(owner), eq(gear), anyInt())).thenCallRealMethod();
        try (var factory = mockStatic(DataProviderFactory.class)) {
            factory.when(() -> DataProviderFactory.getDataProvider(WZFiles.CHARACTER)).thenReturn(provider);
            assertFalse(info.canWearEquipment(owner, gear, -114));
            assertFalse(info.canWearEquipment(owner, gear, -138));
            assertFalse(info.canWearEquipment(owner, gear, -131));
            assertTrue(info.canWearEquipment(owner, gear, -130));

            when(equipped.getItem((short) -130)).thenReturn(gear);
            when(owner.getPetEquipItemId(anyByte())).thenCallRealMethod();
            assertEquals(1802771, owner.getPetEquipItemId((byte) 1));
            when(owner.getPet(1)).thenReturn(first);
            assertEquals(0, owner.getPetEquipItemId((byte) 1));
            assertSame(gear, equipped.getItem((short) -130));

            when(owner.getJob()).thenReturn(Job.GM);
            assertFalse(info.canWearEquipment(owner, gear, -130));
            when(gear.getItemId()).thenReturn(1802100);
            assertTrue(info.canWearEquipment(owner, gear, -131));
            assertFalse(info.canWearEquipment(owner, gear, -130));
            when(gear.getItemId()).thenReturn(1812001);
            assertTrue(info.canWearEquipment(owner, gear, -133));
            assertFalse(info.canWearEquipment(owner, gear, -33));
            when(first.isSummoned()).thenReturn(false);
            assertFalse(info.canWearEquipment(owner, gear, -133));
            verify(provider, only()).getData("PetEquip/01802771.img");
        }
    }
}
