package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.manipulator.KarmaManipulator;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TradeDeliveryTest {
    private static final int ID = 2000000;
    private final ItemInformationProvider info = mock(ItemInformationProvider.class);

    private record Bag(Client client, Inventory items) {}

    private Bag bag(int slots) {
        Client client = mock(Client.class);
        Character chr = mock(Character.class);
        Inventory items = new Inventory(chr, InventoryType.USE, (short) slots);
        when(client.getPlayer()).thenReturn(chr);
        when(chr.getInventory(InventoryType.USE)).thenReturn(items);
        when(info.getSlotMax(client, ID)).thenReturn((short) 100);
        return new Bag(client, items);
    }

    private Item stack(int count) {
        return new Item(ID, (short) 1, (short) count);
    }

    private MockedStatic<ItemInformationProvider> mockItems() {
        var provider = mockStatic(ItemInformationProvider.class);
        provider.when(ItemInformationProvider::getInstance).thenReturn(info);
        return provider;
    }

    @Test
    void fullBagCannotPartiallyMergeDifferentFlagsOrConsumeKarma() {
        try (var ignored = mockItems()) {
            Bag recipient = bag(1);
            Item partial = stack(90);
            recipient.items.addItem(partial);
            Item incoming = stack(5);
            KarmaManipulator.setKarmaFlag(incoming);
            assertNull(Trade.planDelivery(recipient.client, List.of(stack(3), incoming)));
            assertTrue(KarmaManipulator.hasKarmaFlag(incoming));
            assertEquals(90, partial.getQuantity());
            assertEquals(5, incoming.getQuantity());
        }
    }

    @Test
    void cancellingReturnsOriginalKarmaGiftAndExpirationWithoutPartialMerge() {
        try (var ignored = mockItems()) {
            Bag bag = bag(2);
            Item old = stack(10);
            Item original = stack(7);
            KarmaManipulator.setKarmaFlag(old);
            KarmaManipulator.setKarmaFlag(original);
            bag.items.addItem(old);
            original.setSN(890);
            original.setGiftFrom("Original");
            original.setExpiration(2300000000000L);
            InventoryTransfer refund = Trade.planDelivery(bag.client, List.of(original), false);
            assertTrue(refund.apply(() -> true));
            assertEquals(10, old.getQuantity());
            Item returned = bag.items.getItem((short) 2);
            assertTrue(KarmaManipulator.hasKarmaFlag(returned));
            assertEquals(7, returned.getQuantity());
            assertEquals(890, returned.getSN());
            assertEquals("Original", returned.getGiftFrom());
            assertEquals(original.getExpiration(), returned.getExpiration());
        }
    }

    @Test
    void staleSecondBagCannotLeaveFirstBagCredited() {
        try (var ignored = mockItems()) {
            Bag a = bag(1);
            Bag b = bag(1);
            Item partial = stack(10);
            a.items.addItem(partial);
            InventoryTransfer left = Trade.planDelivery(a.client, List.of(stack(3)));
            InventoryTransfer right = Trade.planDelivery(b.client, List.of(stack(7)));
            Item occupant = stack(1);
            b.items.addItem(occupant);
            assertFalse(Trade.deliverBoth(left, right));
            assertEquals(10, partial.getQuantity());
            assertSame(occupant, b.items.getItem((short) 1));
            assertEquals(1, occupant.getQuantity());
        }
    }

    @Test
    void bilateralSettlementPreservesMetadataAndCannotRepeat() {
        try (var ignored = mockItems()) {
            Bag a = bag(2);
            Bag b = bag(1);
            Item old = stack(3);
            a.items.addItem(old);
            Item gift = stack(7);
            gift.setGiftFrom("Sender");
            gift.setSN(456);
            gift.setExpiration(2300000000000L);
            InventoryTransfer left = Trade.planDelivery(a.client, List.of(gift));
            InventoryTransfer right = Trade.planDelivery(b.client, List.of(stack(4)));
            assertTrue(Trade.deliverBoth(left, right));
            assertFalse(Trade.deliverBoth(left, right));
            Item received = a.items.getItem((short) 2);
            assertEquals(3, old.getQuantity());
            assertEquals(7, received.getQuantity());
            assertEquals("Sender", received.getGiftFrom());
            assertEquals(456, received.getSN());
            assertEquals(gift.getExpiration(), received.getExpiration());
            assertEquals(4, b.items.getItem((short) 1).getQuantity());
        }
    }
}
