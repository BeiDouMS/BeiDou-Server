package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.constants.id.ItemId;
import org.gms.server.ItemInformationProvider;
import org.gms.support.OfflineSkillContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class ProjectileCostTest {
    private final Character player = mock(Character.class);
    private final Client client = mock(Client.class);
    private final Inventory bag = mock(Inventory.class);

    @BeforeEach void prepare() {
        when(player.getClient()).thenReturn(client);
        when(client.getPlayer()).thenReturn(player);
        when(player.getInventory(InventoryType.USE)).thenReturn(bag);
    }

    private Item slot(int id, int slot, int count) {
        var item = mock(Item.class);
        when(item.getItemId()).thenReturn(id);
        when(item.getPosition()).thenReturn((short) slot);
        when(item.getQuantity()).thenReturn((short) count);
        when(bag.getItem((short) slot)).thenReturn(item);
        return item;
    }

    @Test void otherSlotsDoNotTriggerRechargingOrNarrowLargeCosts() {
        slot(ItemId.BALANCED_FURY, 1, 2);
        var arrow = slot(2060000, 2, 800);
        try (var items = mockStatic(InventoryManipulator.class)) {
            assertTrue(new ProjectileCost(arrow, (short) 2, (short) 510).consume(player));
            items.verify(() -> InventoryManipulator.removeFromSlot(client, InventoryType.USE, (short) 2,
                    (short) 510, false, true));
            items.verifyNoMoreInteractions();
        }
    }

    @Test void selectedFuryRechargesOnlyTheMissingQuantity() {
        var star = slot(ItemId.BALANCED_FURY, 1, 11);
        var provider = mock(ItemInformationProvider.class);
        when(provider.getSlotMax(client, ItemId.BALANCED_FURY)).thenReturn((short) 900);
        try (var items = mockStatic(InventoryManipulator.class);
             var providers = mockStatic(ItemInformationProvider.class)) {
            providers.when(ItemInformationProvider::getInstance).thenReturn(provider);
            assertTrue(new ProjectileCost(star, (short) 1, (short) 1).consume(player));
            items.verify(() -> InventoryManipulator.removeFromSlot(client, InventoryType.USE, (short) 1,
                    (short) -889, false, true));
        }
    }

    @Test void emptyReplacedOrDepletedSlotCannotBeCharged() {
        var arrow = slot(2060000, 2, 20);
        var cost = new ProjectileCost(arrow, (short) 2, (short) 20);
        assertTrue(cost.available(player));
        try (var items = mockStatic(InventoryManipulator.class)) {
            when(bag.getItem((short) 2)).thenReturn(null);
            assertFalse(cost.consume(player));
            slot(2060000, 2, 20);
            assertFalse(cost.consume(player));
            when(bag.getItem((short) 2)).thenReturn(arrow);
            when(arrow.getQuantity()).thenReturn((short) 19);
            assertFalse(cost.consume(player));
            items.verifyNoInteractions();
            verify(bag, times(3)).unlockInventory();
        }
    }
}
