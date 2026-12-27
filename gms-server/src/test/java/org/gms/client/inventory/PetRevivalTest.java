package org.gms.client.inventory;

import org.gms.constants.inventory.ItemConstants;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import static java.util.concurrent.TimeUnit.DAYS;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PetRevivalTest {
    private static final short PET = 1, WATER = 2;

    private static final class Fixture {
        final Inventory bag = new Inventory(null, InventoryType.CASH, (short) 4);
        final Pet selected = mock(Pet.class);
        final Item doll = new Item(5000001, PET, (short) 1) {
            @Override public Pet getPet() { return selected; }
            @Override public int getPetId() { return 42; }
        };

        Fixture() {
            when(selected.getUniqueId()).thenReturn(42);
            when(selected.getItemId()).thenReturn(doll.getItemId());
            when(selected.getPosition()).thenReturn(PET);
            bag.addItemAt(PET, doll);
        }

        Item water(int count) {
            Item item = new Item(5180000, WATER, (short) count);
            bag.addItemAt(WATER, item);
            return item;
        }
    }

    @Test void twoConfirmationsConsumeOneWaterAndExtendOnlyOnce() throws Exception {
        var f = new Fixture();
        var water = f.water(2);
        long before = System.currentTimeMillis();
        try (var pool = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            var a = pool.submit(() -> { start.await(); return PetRevival.commit(f.bag, f.selected); });
            var b = pool.submit(() -> { start.await(); return PetRevival.commit(f.bag, f.selected); });
            start.countDown();
            assertNotEquals(a.get() == null, b.get() == null);
        }
        assertEquals(1, water.getQuantity());
        assertTrue(f.doll.getExpiration() >= before + DAYS.toMillis(90));
        assertTrue(f.doll.getExpiration() <= System.currentTimeMillis() + DAYS.toMillis(90));
        assertNull(PetRevival.commit(f.bag, f.selected));
        assertSame(water, f.bag.getItem(WATER));
    }

    @Test void staleSelectionAndUnavailableWaterLeaveTheDollUnchanged() {
        var f = new Fixture();
        assertNull(PetRevival.commit(f.bag, f.selected));
        var water = f.water(1);
        water.setExpiration(1);
        assertNull(PetRevival.commit(f.bag, f.selected));
        water.setExpiration(-1);
        when(f.selected.getUniqueId()).thenReturn(43);
        assertNull(PetRevival.commit(f.bag, f.selected));
        when(f.selected.getUniqueId()).thenReturn(42);
        when(f.selected.isSummoned()).thenReturn(true);
        assertNull(PetRevival.commit(f.bag, f.selected));
        when(f.selected.isSummoned()).thenReturn(false);
        assertEquals(-1, f.doll.getExpiration());
        assertSame(water, f.bag.getItem(WATER));
        assertNotNull(PetRevival.commit(f.bag, f.selected));
        assertNull(f.bag.getItem(WATER));
    }

    @Test void slotReplacementRestrictionsAndLocksFailClosed() {
        var f = new Fixture();
        var water = f.water(1);
        try (var rules = mockStatic(PetTemplateRules.class)) {
            rules.when(() -> PetTemplateRules.forItem(5000001)).thenReturn(new PetTemplateRules(false, true));
            assertNull(PetRevival.commit(f.bag, f.selected));
        }
        var locked = new Item(5180000, WATER, (short) 1) {
            @Override public short getFlag() { return ItemConstants.LOCK; }
        };
        f.bag.removeSlot(WATER);
        f.bag.addItemAt(WATER, locked);
        assertNull(PetRevival.commit(f.bag, f.selected));
        f.bag.removeSlot(WATER);
        f.bag.addItemAt(WATER, water);
        f.bag.removeSlot(PET);
        var other = new Fixture();
        f.bag.addItemAt(PET, other.doll);
        assertNull(PetRevival.commit(f.bag, f.selected));
        assertEquals(-1, other.doll.getExpiration());
        assertSame(water, f.bag.getItem(WATER));
    }

    @Test void unexpectedDebitFailureRollsBackTheExtension() {
        var f = new Fixture();
        var broken = new Item(5180000, WATER, (short) 2) {
            @Override public void setQuantity(short value) { throw new IllegalStateException(); }
        };
        f.bag.addItemAt(WATER, broken);
        assertThrows(IllegalStateException.class, () -> PetRevival.commit(f.bag, f.selected));
        assertEquals(-1, f.doll.getExpiration());
        assertEquals(2, broken.getQuantity());
    }
}
