package org.gms.client.inventory.manipulator;

import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DropCapacityTest {
    private static Item stack(int qty, int flag) {
        return new Item(2000000, (short) 1, (short) qty) {
            @Override
            public short getFlag() {
                return (short) flag;
            }
        };
    }

    private static Inventory bag(int capacity, Item... items) {
        Inventory inv = new Inventory(null, InventoryType.USE, (short) capacity);
        for (Item item : items) inv.addItem(item);
        return inv;
    }

    @Test
    void differentFlagsCannotUseTheLastPartialStack() {
        Item old = stack(99, 0);
        DropCapacity.Bag view = new DropCapacity.Bag(bag(1, old));
        assertFalse(view.reserve(stack(1, 1), 100, false, true));
        assertEquals(99, old.getQuantity());
    }

    @Test
    void partialFailureDoesNotMutateSourceOrBag() {
        Item old = stack(95, 1);
        Item batch = stack(106, 1);
        Inventory inv = bag(2, old);
        assertFalse(new DropCapacity.Bag(inv).reserve(batch, 100, false, true));
        assertEquals(95, old.getQuantity());
        assertEquals(106, batch.getQuantity());
        assertEquals(1, inv.list().size());
    }

    @Test
    void allIncomingStacksShareOneFreeSlotBudget() {
        Item old = stack(98, 1);
        DropCapacity.Bag view = new DropCapacity.Bag(bag(2, old));
        assertTrue(view.reserve(stack(3, 1), 100, false, false));
        assertTrue(view.reserve(stack(99, 1), 100, false, false));
        List<DropCapacity.Placement> result = new ArrayList<>();
        view.collect(result);
        assertEquals(List.of(100, 100), result.stream().map(r -> (int) r.quantity()).toList());
        assertFalse(view.reserve(stack(1, 1), 100, false, false));
        assertEquals(98, old.getQuantity());
    }

    @Test
    void capturesTheStartingQuantityEvenIfTheBagChangesBeforeCollect() {
        Item old = stack(90, 0);
        DropCapacity.Bag view = new DropCapacity.Bag(bag(1, old));
        assertTrue(view.reserve(stack(5, 0), 100, false, false));
        old.setQuantity((short) 95);
        List<DropCapacity.Placement> result = new ArrayList<>();
        view.collect(result);
        assertEquals(90, result.getFirst().initial());
        assertEquals(95, result.getFirst().quantity());
    }

    @Test
    void wholeStacksNeverMergeAndInvalidCountsFail() {
        DropCapacity.Bag view = new DropCapacity.Bag(bag(2, stack(2, 0)));
        assertFalse(view.reserve(stack(1, 0), 0, false, false));
        assertFalse(view.reserve(stack(0, 0), 100, false, false));
        assertTrue(view.reserve(stack(800, 0), 800, true, false));
        assertFalse(view.reserve(stack(1, 0), 1, true, false));
    }

    @Test
    void separateGiftMetadataRequiresSeparateSlots() {
        Item gift = stack(1, 0);
        gift.setGiftFrom("gift");
        Inventory inv = bag(2, stack(1, 0));
        assertFalse(new DropCapacity.Bag(inv).reserve(gift, 100, false, true));
        DropCapacity.Bag view = new DropCapacity.Bag(inv);
        assertTrue(view.reserve(gift, 100, false, false));
        List<DropCapacity.Placement> result = new ArrayList<>();
        view.collect(result);
        assertEquals(2, result.getFirst().slot());
    }
}
