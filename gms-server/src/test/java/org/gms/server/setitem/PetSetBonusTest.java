package org.gms.server.setitem;

import org.gms.client.Character;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.Pet;
import org.gms.dao.entity.SetItemDO;
import org.gms.net.packet.Packet;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class PetSetBonusTest {
    private final Character chr = mock(Character.class);
    private final Inventory cash = mock(Inventory.class);
    private final Inventory worn = mock(Inventory.class);

    private Pet pet(int id, int uid) {
        Pet pet = mock(Pet.class);
        when(pet.getItemId()).thenReturn(id);
        when(pet.getUniqueId()).thenReturn(uid);
        when(pet.isSummoned()).thenReturn(true);
        Item wrapper = item(id);
        when(wrapper.getPetId()).thenReturn(uid);
        when(cash.findByCashId(uid)).thenReturn(wrapper);
        return pet;
    }

    private static Item item(int id) {
        Item item = mock(Item.class);
        when(item.getItemId()).thenReturn(id);
        return item;
    }

    private SetWearing capture(SetCatalog catalog, Pet... pets) {
        when(chr.getInventory(InventoryType.EQUIPPED)).thenReturn(worn);
        when(chr.getInventory(InventoryType.CASH)).thenReturn(cash);
        when(chr.getPets()).thenReturn(pets);
        return SetWearing.capture(catalog, chr);
    }

    private static SetItemDO row(int id, int count, String members) {
        return SetItemDO.builder().setId(id).completeCount(count).itemIds(members).enabled(1).build();
    }

    @Test
    void summonedCurrentRankOnlyAndNoGhostOrDuplicatedTemplate() throws IOException {
        var catalog = SetCatalog.read(List.of());
        assertEquals(812, catalog.items().get(5002197));
        Pet a = pet(5002197, 1), b = pet(5002198, 2), c = pet(5002199, 3);
        assertEquals(0, capture(catalog).total().pad);
        assertEquals(8, capture(catalog, a).total().pad);
        assertEquals(8, capture(catalog, a, pet(5002197, 4)).total().pad);
        assertEquals(10, capture(catalog, a, b).total().pad);
        assertEquals(18, capture(catalog, c, a, b).total().pad);
        assertEquals(18, capture(catalog, a, b, c).total().mad);
        when(b.isSummoned()).thenReturn(false);
        assertEquals(10, capture(catalog, a, b, c).total().pad);
        when(cash.findByCashId(3).getExpiration()).thenReturn(1L);
        assertEquals(8, capture(catalog, a, b, c).total().pad);
        when(cash.findByCashId(1)).thenReturn(null);
        assertEquals(0, capture(catalog, a, b, c).total().pad);
    }

    @Test
    void lunarMembershipDoesNotDoubleGrantAndAlternativesShareOnePart() throws IOException {
        var catalog = SetCatalog.read(List.of());
        assertEquals(10, catalog.definitions().get(813).lunarGroup);
        assertEquals(7, catalog.definitions().values().stream().filter(d -> d.lunarGroup != 0).count());
        assertEquals(9, capture(catalog, pet(5002200, 1), pet(5002201, 2), pet(5002202, 3)).total().pad);
        assertEquals(3, capture(catalog, pet(5001006, 4), pet(5001007, 5)).total().pad);
        assertEquals(1, catalog.definitions().get(416).requiredParts());
    }

    @Test
    void expandedLunarFourChooseThreeAndAlternativesUseRealSummonedParts() throws IOException {
        var catalog = SetCatalog.read(List.of(), id -> true);
        var first = pet(5002528, 1);
        var second = pet(5002529, 2);
        var third = pet(5002530, 3);
        assertEquals(5, capture(catalog, first).total().pad);
        assertEquals(7, capture(catalog, second, first).total().mad);
        assertEquals(9, capture(catalog, first, third, second).total().pad);
        when(cash.findByCashId(1).getExpiration()).thenReturn(1L);
        assertEquals(7, capture(catalog, first, third, second).total().pad);

        assertEquals(18, capture(catalog, pet(5002831, 4), pet(5002829, 5), pet(5002830, 6)).total().pad);
        var a = pet(5002884, 7);
        var substitute = pet(5002887, 8);
        var b = pet(5002888, 9);
        var c = pet(5002886, 10);
        assertEquals(10, capture(catalog, a, substitute, b).total().pad);
        assertEquals(18, capture(catalog, substitute, b, c).total().mad);
        assertEquals(0, capture(catalog, pet(5002846, 11)).total().pad);
    }

    @Test
    void oldEquipRowsUseOneCreditPerPartAndMergeUnlockedTiersOnce() throws IOException {
        var row = row(57, 3, "1072619,1072629,1112682,1112689,1132013,1132136");
        row.setTiersJson("""
                {"tiers":[{"count":1,"stats":{"pad":3},"statsPercent":{"strR":3}},
                {"count":2,"stats":{"pad":6},"statsPercent":{"strR":7}},
                {"count":3,"stats":{"pad":70},"enabled":false}]}
                """);
        var catalog = SetCatalog.read(List.of(row));
        var items = List.of(item(1112689), item(1112682), item(1112682), item(1072619), item(1132013), item(5002197));
        when(worn.list()).thenReturn(items);
        var view = capture(catalog);
        assertEquals(Map.of(107, 1072619, 111, 1112682, 113, 1132013), view.parts(57));
        assertEquals(9, view.total().pad);
        assertEquals(15, SetBonus.percent(159, view.total().strR));
        assertEquals(40000000, SetBonus.percent(2000000000, 2));
        when(worn.list()).thenReturn(List.of());
        assertEquals(0, capture(catalog).total().pad);
    }

    @Test
    void operatorOverridesAndExplicitDisablingTakePrecedenceWithoutDuplicatingMappings() throws IOException {
        var disabled = row(812, 3, "5002197,5002198,5002199");
        disabled.setEnabled(0);
        var a = row(5, 1, "1112000");
        var b = row(99, 1, "1112000");
        var catalog = SetCatalog.read(List.of(b, disabled, a, row(60, 1, "5002200")));
        assertFalse(catalog.items().containsKey(5002197));
        assertEquals(60, catalog.items().get(5002200));
        assertFalse(catalog.definitions().containsKey(813));
        assertTrue(catalog.definitions().get(5).itemIds.isEmpty());
        assertEquals(99, catalog.items().get(1112000));
        assertEquals(99, SetCatalog.read(List.of(a, b)).items().get(1112000));
        a.setSortOrder(-1);
        assertEquals(5, SetCatalog.read(List.of(b, a)).items().get(1112000));
    }

    @Test
    void independentSourceSetsSharingTheSameGrantCountOnceRegardlessOfSlotOrder() throws IOException {
        var catalog = SetCatalog.read(List.of());
        Pet a = pet(5001000, 11), b = pet(5001001, 12), c = pet(5001002, 13);
        var view = capture(catalog, c, b, a);
        assertEquals(3, view.total().pad);
        assertEquals(3, capture(catalog, a, b, c).total().mad);
        assertEquals(1, view.parts(392).size());
        assertTrue(view.parts(397).isEmpty());
        assertTrue(view.parts(399).isEmpty());
        assertEquals(1, capture(catalog, c, b).parts(397).size());
        assertEquals(1, capture(catalog, c).parts(399).size());
        Pet d = pet(5001003, 14), e = pet(5001004, 15), f = pet(5001005, 16);
        assertEquals(5, capture(catalog, d, f, e).total().pad);
        assertEquals(8, capture(catalog, b, e, f).total().mad);
        when(e.isSummoned()).thenReturn(false);
        assertEquals(1, capture(catalog, e, f).parts(400).size());
    }

    @Test
    void alternativesDoNotUnlockUnreachableRanksAndIncompleteSeriesRetainOnlyConfirmedStats() throws IOException {
        var catalog = SetCatalog.read(List.of());
        assertEquals(3, capture(catalog, pet(5000239, 1), pet(5000239, 2), pet(5000239, 3)).total().pad);
        assertEquals(3, capture(catalog, pet(5000240, 4), pet(5000452, 5)).total().pad);
        assertEquals(5, capture(catalog, pet(5000430, 6), pet(5000431, 7), pet(5000432, 8)).total().pad);
        assertEquals(5, capture(catalog, pet(5000961, 9), pet(5000962, 10), pet(5000960, 11)).total().mad);
        assertEquals(3, capture(catalog, pet(5000759, 12), pet(5000760, 13), pet(5000761, 14)).total().mad);
    }

    @Test
    void reconnectInvalidatesCachedGearAndSupersededSnapshotsCannotOverwriteNewerSlots() throws Exception {
        var ctor = Character.class.getDeclaredConstructor();
        ctor.setAccessible(true);
        var owner = spy(ctor.newInstance());
        var dirty = Character.class.getDeclaredField("equipchanged");
        dirty.setAccessible(true);
        dirty.setBoolean(owner, false);
        doNothing().when(owner).reapplyLocalStats();
        owner.restoreWornStats();
        assertTrue(dirty.getBoolean(owner));
        verify(owner).reapplyLocalStats();

        doNothing().when(owner).sendPacket(any());
        long before = owner.beginSetSnapshot(true);
        assertEquals(before, owner.beginSetSnapshot(false));
        long latest = owner.beginSetSnapshot(true);
        Packet stale = mock(Packet.class);
        Packet first = mock(Packet.class);
        Packet last = mock(Packet.class);
        owner.sendSetPackets(latest, List.of(first, last));
        owner.sendSetPackets(before, List.of(stale));
        var order = inOrder(owner);
        order.verify(owner).sendPacket(first);
        order.verify(owner).sendPacket(last);
        verify(owner, never()).sendPacket(stale);
    }

    @Test
    void rideEligibilityFollowsDistinctSummonedPartsAndExpiry() throws IOException {
        var all = SetCatalog.read(List.of(), id -> true);
        var rides = all.definitions().get(40).ridePreview;
        var a = pet(5000084, 1);
        var aa = pet(5000091, 2);
        var b = pet(5000092, 3);
        var c = pet(5000093, 4);
        assertNull(rides.get(capture(all, a, aa).parts(40).size()));
        assertEquals(80001037, rides.get(capture(all, a, aa, b).parts(40).size()));
        var full = capture(all, a, b, c);
        assertEquals(80001039, rides.get(full.parts(40).size()));
        assertTrue(full.total().isEmpty());
        when(cash.findByCashId(4).getExpiration()).thenReturn(1L);
        assertEquals(80001037, rides.get(capture(all, a, b, c).parts(40).size()));
        when(a.isSummoned()).thenReturn(false);
        assertNull(rides.get(capture(all, a, b, c).parts(40).size()));
    }

    @Test
    void gearAndUnicornAlternativesFollowSummonSlots() throws IOException {
        var catalog = SetCatalog.read(List.of(row(40, 3, "5000084,5000089,5000090,5000091,5000092,5000093")));
        Item tag = item(1802100);
        when(tag.getPosition()).thenReturn((short) -131);
        var a = pet(5000084, 1);
        capture(catalog, a);
        assertFalse(SetItemManager.activePetGear(chr).test(tag));
        assertEquals(2, capture(catalog, a, pet(5000091, 2), pet(5000092, 3)).parts(40).size());
        assertTrue(SetItemManager.activePetGear(chr).test(tag));
        when(worn.list()).thenReturn(List.of(tag));
        assertEquals(Map.of(131, 1802100), SetWearing.capture(catalog, chr).petGear());
        when(tag.getExpiration()).thenReturn(1L);
        assertFalse(SetItemManager.activePetGear(chr).test(tag));
        assertTrue(SetWearing.capture(catalog, chr).petGear().isEmpty());
        when(tag.getExpiration()).thenReturn(-1L);
        when(cash.findByCashId(2)).thenReturn(null);
        assertFalse(SetItemManager.activePetGear(chr).test(tag));
    }
}
