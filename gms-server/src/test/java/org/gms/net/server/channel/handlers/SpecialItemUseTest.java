package org.gms.net.server.channel.handlers;

import org.gms.client.Client;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.constants.inventory.ItemConstants;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class SpecialItemUseTest {
    private final Inventory cash = new Inventory(null, InventoryType.CASH, (short) 192);
    private final Inventory etc = new Inventory(null, InventoryType.ETC, (short) 192);
    private final Inventory use = new Inventory(null, InventoryType.USE, (short) 1);
    private final Item stone = new Item(5060023, (short) 168, (short) 2);
    private final Item box = new Item(4170041, (short) 189, (short) 1);

    SpecialItemUseTest() {
        cash.addItemFromDB(stone);
        etc.addItemFromDB(box);
    }

    private ToolRewards.Result purify(int value) {
        return ToolRewards.settle(cash, stone.getPosition(), etc, box.getPosition(), use, id -> true, n -> value);
    }

    @Test void consumesExactSlotsOnceAndHonorsLastBucket() {
        assertEquals(2340000, purify(99).prize());
        assertEquals(1, stone.getQuantity());
        assertNull(etc.getItem((short) 189));
        assertEquals(2340000, use.getItem((short) 1).getItemId());
        assertNotNull(purify(0).error());
        assertEquals(1, stone.getQuantity());
    }

    @Test void fullBagOrBrokenPoolRejectsBeforeRolling() {
        assertNotNull(ToolRewards.settle(cash, (short) 168, etc, (short) 189, use,
                i -> i != 2340000, n -> fail()).error());
        use.addItemFromDB(new Item(2000000, (short) 1, (short) 1));
        assertNotNull(ToolRewards.settle(cash, (short) 168, etc, (short) 189, use,
                i -> true, n -> fail()).error());
        assertEquals(2, stone.getQuantity());
        assertSame(box, etc.getItem((short) 189));
    }

    @Test void lockExpirationWrongSlotAndInvalidRollDoNotConsume() {
        assertNotNull(purify(100).error());
        assertNotNull(ToolRewards.settle(cash, (short) 1, etc, (short) 189, use, i -> true, n -> 0).error());
        stone.setFlag((short) ItemConstants.LOCK);
        assertNotNull(purify(0).error());
        stone.setFlag((short) 0);
        box.setExpiration(1);
        assertNotNull(purify(0).error());
        assertEquals(2, stone.getQuantity());
        assertSame(box, etc.getItem((short) 189));
    }

    @Test void rejectsDuplicateSerialEvenOnStackableTools() {
        Client c = mock(Client.class);
        assertFalse(SpecialItemUse.reserve(c, 0));
        assertTrue(SpecialItemUse.reserve(c, 7));
        assertFalse(SpecialItemUse.reserve(c, 7));
        assertFalse(SpecialItemUse.reserve(c, 6));
        assertTrue(SpecialItemUse.reserve(c, 8));
        assertTrue(SpecialItemUse.reserve(mock(Client.class), 1));
    }

    @Test void noLegacyAmbiguousCombinations() {
        short a = 1, b = 2, none = 0;
        assertTrue(SpecialItemUse.valid((byte) 14, 5060023, a, none, 4170041, 0));
        assertFalse(SpecialItemUse.valid((byte) 14, 5060023, a, none, 5060022, 0));
        assertFalse(SpecialItemUse.valid((byte) 16, 2048403, a, b, 2040001, 2040002));
        assertFalse(SpecialItemUse.valid((byte) 16, 2048402, a, b, 2040001, 2040002));
        assertTrue(SpecialItemUse.valid((byte) 17, 2048403, a, b, 2040001, 2040002));
        assertFalse(SpecialItemUse.valid((byte) 18, 5821000, a, b, 5820001, 0));
        assertTrue(SpecialItemUse.valid((byte) 18, 5821000, a, none, 5820001, 0));
        assertFalse(SpecialItemUse.valid((byte) 19, 5900000, a, b, 1, 2));
        assertFalse(SpecialItemUse.accepts((byte) 15));
    }
}
