package org.gms.client.inventory;

import org.gms.client.inventory.manipulator.DropCapacity;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@org.junit.jupiter.api.extension.ExtendWith(org.gms.support.OfflineGameContext.class)
class InventoryTransferTest {
    private static Item stack(int n) {
        Item result = new Item(2000000, (short) 1, (short) n);
        result.setGiftFrom("sender");
        return result;
    }

    @Test
    void failedDepositAndChangedSourceNeverConsumeTheSource() {
        Inventory inv = new Inventory(null, InventoryType.USE, (short) 2);
        Item source = stack(15);
        inv.addItem(source);
        InventoryTransfer transfer = InventoryTransfer.remove(inv, source, (short) 3);
        assertFalse(transfer.apply(() -> false));
        assertEquals(15, source.getQuantity());
        source.setQuantity((short) 13);
        assertFalse(transfer.apply(() -> fail("stale item")));
        assertEquals(13, source.getQuantity());
    }

    @Test
    void additionIsAllOrNothingEvenIfAFreeSlotWasTaken() {
        Inventory inv = new Inventory(null, InventoryType.USE, (short) 2);
        Item existing = stack(99);
        inv.addItem(existing);
        InventoryTransfer transfer = InventoryTransfer.receive(List.of(
                new DropCapacity.Placement(inv, (short) 1, existing, existing, (short) 100),
                new DropCapacity.Placement(inv, (short) 2, null, stack(8), (short) 8)));
        inv.addItem(stack(4));
        assertFalse(transfer.apply(() -> fail("stale destination")));
        assertEquals(99, existing.getQuantity());
        inv.removeSlot((short) 2);
        assertTrue(transfer.apply(() -> true));
        assertEquals(100, existing.getQuantity());
        assertEquals("sender", inv.getItem((short) 2).getGiftFrom());
        assertFalse(transfer.apply(() -> true));
    }

    @Test
    void changedQuantityBeforeTransferAndLostPetIdentityRejectTheEntireMove() {
        Inventory inv = new Inventory(null, InventoryType.USE, (short) 1);
        Item old = stack(90);
        inv.addItem(old);
        DropCapacity.Placement part = new DropCapacity.Placement(inv, (short) 1, old, old, (short) 95);
        old.setQuantity((short) 93);
        InventoryTransfer changes = InventoryTransfer.receive(List.of(part));
        assertFalse(changes.apply(() -> fail("quantity changed")));
        assertEquals(93, old.getQuantity());
        Item pet = new Item(5000100, (short) 1, (short) 1) {
            @Override
            public int getPetId() { return 41; }
        };
        assertNull(InventoryTransfer.receive(List.of(
                new DropCapacity.Placement(inv, (short) 1, null, pet, (short) 1))));
    }

    @Test
    void competingInventoryLockDoesNotWaitForThePlayerLock() throws Exception {
        Inventory inv = new Inventory(null, InventoryType.USE, (short) 1);
        Item source = stack(5);
        inv.addItem(source);
        InventoryTransfer transfer = InventoryTransfer.remove(inv, source, (short) 5);
        CountDownLatch held = new CountDownLatch(1);
        CountDownLatch stop = new CountDownLatch(1);
        Thread another = Thread.startVirtualThread(() -> {
            inv.lockInventory();
            try {
                held.countDown();
                stop.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                inv.unlockInventory();
            }
        });
        try {
            assertTrue(held.await(2, TimeUnit.SECONDS));
            assertFalse(transfer.apply(() -> true));
        } finally {
            stop.countDown();
            another.join();
        }
        assertSame(source, inv.getItem((short) 1));
        assertTrue(transfer.apply(() -> true));
        assertNull(inv.getItem((short) 1));
    }
}
