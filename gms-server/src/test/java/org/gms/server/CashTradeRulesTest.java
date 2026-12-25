package org.gms.server;

import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Item;
import org.gms.constants.inventory.ItemConstants;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CashTradeRulesTest {
    @Test
    void requireWholeUnrestrictedCashAndBindOnlyTheDeliveredCopy() {
        try (var data = mockStatic(ItemInformationProvider.class)) {
            var info = mock(ItemInformationProvider.class);
            data.when(ItemInformationProvider::getInstance).thenReturn(info);
            when(info.itemExists(anyInt())).thenReturn(true);
            when(info.isCash(anyInt())).thenReturn(true);
            var item = new Item(5072000, (short) 1, (short) 2);
            assertTrue(CashTradeRules.allowed(item, 2, 0));
            assertFalse(CashTradeRules.allowed(item, 1, 0));
            for (int id : new int[]{2000001, 5000001, 5030001, 5140000, 5251000, 5400000, 5401000}) {
                assertFalse(CashTradeRules.allowed(new Item(id, (short) 1, (short) 2), 2, 0));
            }
            var copy = item.copy();
            CashTradeRules.bind(copy);
            assertTrue(copy.hasUntradeableFlag());
            assertTrue(CashTradeRules.bound(copy));
            assertFalse(CashTradeRules.allowed(copy, 2, 0));
            assertEquals(0, item.getFlag());
            for (short flag : new short[]{ItemConstants.LOCK, ItemConstants.ACCOUNT_SHARING,
                    ItemConstants.MERGE_UNTRADEABLE, ItemConstants.SANDBOX, ItemConstants.UNTRADEABLE}) {
                item.setFlag(flag);
                assertFalse(CashTradeRules.allowed(item, 2, 0));
            }
            item.setFlag((short) 0);
            when(info.isDropRestricted(5072000)).thenReturn(true);
            assertFalse(CashTradeRules.allowed(item, 2, 0));
        }
    }

    @Test
    void equipmentMustMatchReceiverGenderAndNoRelationshipRing() {
        try (var data = mockStatic(ItemInformationProvider.class)) {
            var info = mock(ItemInformationProvider.class);
            data.when(ItemInformationProvider::getInstance).thenReturn(info);
            when(info.itemExists(anyInt())).thenReturn(true);
            when(info.isCash(anyInt())).thenReturn(true);
            var male = new Equip(1000001, (short) 1);
            assertTrue(CashTradeRules.allowed(male, 1, 0));
            assertFalse(CashTradeRules.allowed(male, 1, 1));
            assertTrue(CashTradeRules.allowed(new Equip(1002000, (short) 1), 1, 1));
            assertFalse(CashTradeRules.allowed(new Equip(1112803, (short) 1), 1, 0));
            when(info.isCash(1000001)).thenReturn(false);
            assertFalse(CashTradeRules.allowed(male, 1, 0));
        }
    }
}
