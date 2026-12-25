package org.gms.net.server.channel.handlers;

import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ModifyInventory;
import org.gms.constants.inventory.ItemConstants;
import org.gms.dao.model.StoreRow;
import org.gms.server.ItemInformationProvider;
import org.gms.service.persistence.FusionUseDataService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@org.junit.jupiter.api.extension.ExtendWith(org.gms.support.OfflineGameContext.class)
class FusionUseTest {
    private static final short MACHINE = 150, A = 151, B = 152;
    private final ItemInformationProvider info = mock(ItemInformationProvider.class);
    private final Inventory bag = new Inventory(null, InventoryType.USE, (short) 192);

    private org.mockito.MockedStatic<ItemInformationProvider> provider;

    @org.junit.jupiter.api.AfterEach
    void releaseProvider() {
        if (provider != null) provider.close();
    }

    @BeforeEach
    void setup() {
        provider = mockStatic(ItemInformationProvider.class);
        provider.when(ItemInformationProvider::getInstance).thenReturn(info);
        when(info.itemExists(anyInt())).thenReturn(true);
        when(info.getSlotMax(isNull(), anyInt())).thenReturn((short) 100);
        when(info.getEquipStats(anyInt())).thenReturn(Map.of("success", 60));
        when(info.getScrollReqs(anyInt())).thenReturn(List.of());
    }

    private Item put(short slot, int id, int quantity) {
        Item item = new Item(id, slot, (short) quantity);
        bag.addItemFromDB(item);
        return item;
    }

    private FusionUse.Result submit(int machine, int a, int b) {
        return FusionUse.settle(bag, MACHINE, machine, A, B, a, b, info, null, n -> n - 1);
    }

    @Test
    void masteryBooksChargeTheExactSlotsAndKeepOutputBound() {
        Item other = put((short) 1, 2290006, 10);
        Item unbound = put((short) 2, 2290803, 2);
        Item machine = put(MACHINE, 2048400, 2);
        Item first = put(A, 2290006, 3);
        put(B, 2290007, 1);
        var result = submit(2048400, 2290006, 2290007);
        assertNull(result.error());
        assertEquals(1, machine.getQuantity());
        assertEquals(2, first.getQuantity());
        assertNull(bag.getItem(B));
        assertEquals(10, other.getQuantity());
        assertEquals(2, unbound.getQuantity());
        assertEquals(2290803, bag.getItem((short) 3).getItemId());
        assertEquals(ItemConstants.UNTRADEABLE, bag.getItem((short) 3).getFlag());
        assertEquals(List.of(1, 1, 3, 0), result.changes().stream().map(ModifyInventory::getMode).toList());
    }

    @Test
    void oneStackMayBeSelectedTwiceOnlyWhenItHasTwoCopies() throws SQLException {
        Item unbound = put((short) 1, 2049146, 1);
        put(MACHINE, 2048401, 1);
        Item recipe = put(A, 2510001, 1);
        try (var source = mockStatic(FusionUseDataService.class)) {
            var store = mock(FusionUseDataService.class);
            source.when(FusionUseDataService::open).thenReturn(store);
            when(store.settleSelectShopitems(2510001, 2510001)).thenReturn(List.of());
            assertNotNull(FusionUse.settle(bag, MACHINE, 2048401, A, A, 2510001, 2510001, info, null, n -> 0).error());
            assertEquals(1, bag.countById(2048401));
            recipe.setQuantity((short) 2);
            assertNotNull(FusionUse.settle(bag, MACHINE, 2048401, A, A, 2510001, 2510002, info, null, n -> 0).error());
            var result = FusionUse.settle(bag, MACHINE, 2048401, A, A, 2510001, 2510001, info, null, n -> 2);
            assertNull(result.error());
            assertEquals(2049146, result.reward());
            assertEquals(0, bag.countById(2510001));
            assertEquals(0, bag.countById(2048401));
            assertEquals(1, unbound.getQuantity());
            assertEquals(2049146, bag.getItem((short) 2).getItemId());
            assertEquals(ItemConstants.UNTRADEABLE, bag.getItem((short) 2).getFlag());
            assertEquals(2, bag.countById(2049146));
            verify(store, atLeastOnce()).settleSelectShopitems(2510001, 2510001);
        }
    }

    @Test
    void npcRecipesAndFailedShopQueriesCannotDebitEitherInput() throws SQLException {
        put(MACHINE, 2048401, 1);
        put(A, 2510000, 1);
        put(B, 2510001, 1);
        try (var source = mockStatic(FusionUseDataService.class)) {
            var store = mock(FusionUseDataService.class);
            source.when(FusionUseDataService::open).thenReturn(store).thenThrow(new SQLException("offline"));
            when(store.settleSelectShopitems(2510000, 2510001)).thenReturn(List.of(new StoreRow()));
            assertTrue(submit(2048401, 2510000, 2510001).error().contains("NPC"));
            verify(store).settleSelectShopitems(2510000, 2510001);
            assertTrue(submit(2048401, 2510000, 2510001).error().contains("无法核对"));
            source.verify(FusionUseDataService::open, times(2));
            assertEquals(1, bag.countById(2048401));
            assertEquals(1, bag.countById(2510000));
            assertEquals(1, bag.countById(2510001));
        }
    }

    @Test
    void ordinaryScrollBookUsesSelectedCategoriesAndRejectsRestrictedScrolls() {
        put(MACHINE, 2048403, 1);
        put(A, 2043001, 1);
        put(B, 2040301, 1);
        when(info.getScrollReqs(2040301)).thenReturn(List.of(1032000));
        assertNotNull(submit(2048403, 2043001, 2040301).error());
        assertEquals(1, bag.countById(2048403));
        assertEquals(1, bag.countById(2043001));
        when(info.getScrollReqs(2040301)).thenReturn(List.of());
        var result = submit(2048403, 2043001, 2040301);
        assertNull(result.error());
        assertEquals(2028160, result.reward());
        assertEquals(ItemConstants.UNTRADEABLE, bag.findById(2028160).getFlag());
    }

    @Test
    void missingAnyRewardTemplateRejectsBeforeDebitingMaterials() {
        put(MACHINE, 2048401, 1);
        put(A, 2510000, 1);
        put(B, 2510001, 1);
        when(info.itemExists(2049144)).thenReturn(false);
        assertNotNull(submit(2048401, 2510000, 2510001).error());
        assertEquals(1, bag.countById(2048401));
        assertEquals(1, bag.countById(2510000));
        assertEquals(1, bag.countById(2510001));
    }

    @Test
    void fullBagCanReuseConsumedSlotButCannotOverwriteAnotherItem() {
        Inventory full = new Inventory(null, InventoryType.USE, (short) 3);
        Item machine = new Item(2048400, (short) 1, (short) 2);
        full.addItemFromDB(machine);
        full.addItemFromDB(new Item(2290006, (short) 2, (short) 2));
        full.addItemFromDB(new Item(2290007, (short) 3, (short) 2));
        assertNotNull(FusionUse.settle(full, (short) 1, 2048400, (short) 2, (short) 3, 2290006, 2290007,
                info, null, n -> 0).error());
        assertEquals(2, machine.getQuantity());
        assertEquals(2, full.countById(2290006));
        assertEquals(2, full.countById(2290007));
        machine.setQuantity((short) 1);
        var result = FusionUse.settle(full, (short) 1, 2048400, (short) 2, (short) 3, 2290006, 2290007,
                info, null, n -> 0);
        assertNull(result.error());
        assertEquals(2290803, full.getItem((short) 1).getItemId());
        assertEquals(1, full.countById(2290006));
        assertEquals(1, full.countById(2290007));
    }

    @Test
    void shardResultCanMergeBackIntoItsOwnSourceWithoutOverpaying() {
        put(MACHINE, 2048406, 1);
        put(A, 2432138, 3);
        put(B, 2431710, 2);
        var result = submit(2048406, 2432138, 2431710);
        assertNull(result.error());
        assertEquals(2432138, result.reward());
        assertEquals(3, bag.countById(2432138));
        assertEquals(1, bag.countById(2431710));
        assertEquals(0, bag.countById(2048406));
    }

    @Test
    void lockedExpiredAndReplacedSourcesAreRejectedWithoutCrossSlotFallback() {
        put(MACHINE, 2048406, 1);
        Item shard = put(A, 2432578, 1);
        put(B, 2431710, 1);
        shard.setFlag(ItemConstants.LOCK);
        assertNotNull(submit(2048406, 2432578, 2431710).error());
        shard.setFlag((short) 0);
        shard.setExpiration(1);
        assertNotNull(submit(2048406, 2432578, 2431710).error());
        shard.setExpiration(-1);
        when(info.isPickupRestricted(2432138)).thenAnswer(invocation -> {
            put(A, 2432578, 1);
            return false;
        });
        assertNotNull(submit(2048406, 2432578, 2431710).error());
        assertEquals(1, bag.countById(2048406));
        assertEquals(1, bag.countById(2432578));
        assertEquals(1, bag.countById(2431710));
    }

    @Test
    void unsupportedMachinesMysteryBooksAndSpecialScrollsCannotBeRecycled() {
        assertTrue(FusionUse.rewards(2048402, 5062400, 5062401).isEmpty());
        assertTrue(FusionUse.rewards(2048405, 2290000, 2290001).isEmpty());
        assertTrue(FusionUse.rewards(2048400, 2290803, 2290001).isEmpty());
        assertTrue(FusionUse.rewards(2048400, 2290245, 2290002).isEmpty());
        assertTrue(FusionUse.rewards(2048401, 2510000, 2048401).isEmpty());
        for (int id : new int[]{2028158, 2048300, 2048403, 2048753, 2049500, 2049999}) {
            assertTrue(FusionUse.rewards(2048403, 2040001, id).isEmpty());
        }
        assertEquals(List.of(2028159), FusionUse.rewards(2048403, 2040001, 2040801));
        assertTrue(FusionUse.rewards(2048406, 2432129, 2431710).isEmpty());
        var shards = FusionUse.rewards(2048406, 2431753, 2431711);
        assertEquals(19, shards.stream().distinct().count());
        assertTrue(shards.containsAll(List.of(2431753, 2431711, 2433593)));
    }
}
