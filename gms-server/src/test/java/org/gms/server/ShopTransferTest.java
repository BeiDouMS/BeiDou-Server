package org.gms.server;

import org.gms.client.inventory.Item;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ShopTransferTest {
    @Test
    void partialSaleOnlyReturnsSoldItems() {
        Item stack = new Item(2000000, (short) 192, (short) 80);
        stack.setGiftFrom("test");
        Item entry = Shop.soldStack(stack, (short) 3);
        assertEquals(80, stack.getQuantity());
        assertEquals(192, stack.getPosition());
        assertEquals(3, entry.getQuantity());
        assertEquals("test", entry.getGiftFrom());
        assertNotSame(stack, entry);
    }

    @Test
    void pricesRemainExactAndInRange() {
        assertEquals(16777217, Shop.transactionPrice(16777217, 1));
        assertEquals(Integer.MAX_VALUE, Shop.transactionPrice(Integer.MAX_VALUE, 1));
        assertEquals(-1, Shop.transactionPrice(0, 1));
        assertEquals(-1, Shop.transactionPrice(Integer.MAX_VALUE, 2));
        assertEquals(-1, Shop.transactionPrice(1, -1));
    }

    @Test
    void noPartialMergeWhenBagIsFull() {
        Item regular = new Item(2000000, (short) 1, (short) 99);
        Item locked = new Item(2000000, (short) 2, (short) 1) {
            @Override
            public short getFlag() { return 1; }
        };
        assertTrue(Shop.fitsPurchase(List.of(regular), 1, 100, 0));
        assertFalse(Shop.fitsPurchase(List.of(regular, locked), 2, 100, 0));
        assertTrue(Shop.fitsPurchase(List.of(regular, locked), 101, 100, 1));
        assertFalse(Shop.fitsPurchase(List.of(regular), 102, 100, 1));
        assertEquals(99, regular.getQuantity());
    }
}
