package org.gms.client;

import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.manipulator.DropCapacity;
import org.gms.provider.DataDirectoryEntry;
import org.gms.provider.DataProvider;
import org.gms.provider.DataProviderFactory;
import org.gms.server.ItemInformationProvider;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class MercedesEquipmentGrantTest {
    // No gear stats or equipment identity is needed to exercise the two reserved slots.
    private static Item item(int id) {
        return new Item(id, (short) 0, (short) 1);
    }

    @Test
    void firstAdvancementRejectsOneRemainingSlotWithoutGivingEitherItem() {
        Client client = mock(Client.class);
        // 单独执行也必须在空地图目录下初始化 GameConstants，避免污染同 JVM 的后续测试。
        Character player;
        try (var providers = mockStatic(DataProviderFactory.class)) {
            var empty = mock(DataProvider.class);
            when(empty.getRoot()).thenReturn(mock(DataDirectoryEntry.class));
            providers.when(() -> DataProviderFactory.getDataProvider(any())).thenReturn(empty);
            player = Character.getDefault(client);
        }
        when(client.getPlayer()).thenReturn(player);
        player.setLevel(10);
        player.setJob(Job.WIND_ARCHER_BEGINNER);
        var bag = player.getInventory(InventoryType.EQUIP);
        bag.setSlotLimit(1);
        try (var factory = mockStatic(ItemInformationProvider.class)) {
            var items = mock(ItemInformationProvider.class);
            factory.when(ItemInformationProvider::getInstance).thenReturn(items);
            for (int id : new int[]{1522000, 1352000}) {
                when(items.itemExists(id)).thenReturn(true);
                when(items.getEquipById(id)).thenReturn(item(id));
            }
            assertFalse(player.advanceMercedes(2300));
            assertSame(Job.WIND_ARCHER_BEGINNER, player.getJob());
            assertEquals(2300, player.nextMercedesJob());
            assertEquals(1, bag.getNumFreeSlot());
            assertNull(bag.findById(1522000));
            assertNull(bag.findById(1352000));
            verify(items).getEquipById(1522000);
            verify(items).getEquipById(1352000);
        }
    }

    @Test
    void twoFreeSlotsAreCommittedTogetherAndAStalePlanCannotReplay() {
        Client client = mock(Client.class);
        Character player = mock(Character.class);
        var bag = new Inventory(null, InventoryType.EQUIP, (short) 2);
        when(client.getPlayer()).thenReturn(player);
        when(player.getInventory(InventoryType.EQUIP)).thenReturn(bag);
        try (var factory = mockStatic(ItemInformationProvider.class)) {
            var items = mock(ItemInformationProvider.class);
            factory.when(ItemInformationProvider::getInstance).thenReturn(items);
            InventoryTransfer transaction;
            bag.lockInventory();
            try {
                var placements = DropCapacity.plan(client, List.of(item(1522000), item(1352000)));
                assertNotNull(placements);
                assertEquals(2, placements.size());
                transaction = InventoryTransfer.receive(placements);
            } finally {
                bag.unlockInventory();
            }
            assertNotNull(transaction);
            assertFalse(transaction.apply(() -> false));
            assertEquals(2, bag.getNumFreeSlot());
            assertTrue(transaction.apply(() -> true));
            assertNotNull(bag.findById(1522000));
            assertNotNull(bag.findById(1352000));
            assertEquals(0, bag.getNumFreeSlot());
            assertFalse(transaction.apply(() -> fail("stale two-slot plan")));
        }
    }
}
