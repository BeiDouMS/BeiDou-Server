package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.TradeOffer;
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
    void cancellationNeverMovesTheOriginalEvenInAFullBag() {
        try (var ignored = mockItems(); var packets = mockStatic(org.gms.util.PacketCreator.class)) {
            Bag a = bag(1);
            Bag b = bag(1);
            Character left = a.client.getPlayer(), right = b.client.getPlayer();
            Trade sender = new Trade((byte) 0, left);
            Trade receiver = new Trade((byte) 1, right);
            when(left.getTrade()).thenReturn(sender);
            when(right.getTrade()).thenReturn(receiver);
            when(left.getId()).thenReturn(1);
            when(right.getId()).thenReturn(2);
            sender.setPartner(receiver);
            receiver.setPartner(sender);
            sender.setFullTrade(true);
            receiver.setFullTrade(true);
            Item original = stack(7);
            KarmaManipulator.setKarmaFlag(original);
            a.items.addItem(original);
            original.setSN(890);
            original.setGiftFrom("Original");
            original.setExpiration(2300000000000L);
            assertTrue(sender.addItem(TradeOffer.create(a.items, original, (short) 7, (byte) 2)));
            assertEquals(7, original.getQuantity());
            Trade.cancelTrade(left, Trade.TradeResult.PARTNER_CANCEL);
            assertSame(original, a.items.getItem((short) 1));
            assertTrue(KarmaManipulator.hasKarmaFlag(original));
            assertEquals(7, original.getQuantity());
            assertEquals(890, original.getSN());
            assertEquals("Original", original.getGiftFrom());
            assertEquals(2300000000000L, original.getExpiration());
            assertTrue(sender.getItems().isEmpty());
        }
    }

    @Test
    void fullBagsCanSwapDifferentItemsAndPartialStacksAreDebitedOnce() {
        try (var ignored = mockItems()) {
            Bag a = bag(1);
            Bag b = bag(1);
            Item left = stack(4);
            Item right = new Item(ID + 1, (short) 1, (short) 7);
            when(info.getSlotMax(a.client, ID + 1)).thenReturn((short) 100);
            a.items.addItem(left);
            b.items.addItem(right);
            TradeOffer l = TradeOffer.create(a.items, left, (short) 4, (byte) 2);
            TradeOffer r = TradeOffer.create(b.items, right, (short) 7, (byte) 3);
            var first = Trade.planDelivery(a.client, List.of(r.item()), List.of(l));
            var second = Trade.planDelivery(b.client, List.of(l.item()), List.of(r));
            assertTrue(Trade.deliverBoth(first, second));
            assertFalse(Trade.deliverBoth(first, second));
            assertEquals(ID + 1, a.items.getItem((short) 1).getItemId());
            assertEquals(7, a.items.getItem((short) 1).getQuantity());
            assertEquals(ID, b.items.getItem((short) 1).getItemId());
            assertEquals(4, b.items.getItem((short) 1).getQuantity());
            var half = TradeOffer.create(b.items, b.items.getItem((short) 1), (short) 2, (byte) 1);
            var debit = Trade.planDelivery(b.client, List.of(), List.of(half));
            assertTrue(debit.apply(() -> true));
            assertFalse(debit.apply(() -> true));
            assertEquals(2, b.items.getItem((short) 1).getQuantity());
        }
    }

    @Test
    void movedChangedOrOversoldQuotesCannotSettle() {
        try (var ignored = mockItems()) {
            Bag a = bag(2);
            Item item = stack(10);
            a.items.addItem(item);
            assertNull(TradeOffer.create(a.items, item, (short) 11, (byte) 1));
            var quote = TradeOffer.create(a.items, item, (short) 1, (byte) 2);
            item.setQuantity((short) 8);
            assertFalse(quote.current());
            item.setQuantity((short) 10);
            item.setGiftFrom("changed");
            assertNull(Trade.planDelivery(a.client, List.of(), List.of(quote)));
            item.setGiftFrom("");
            assertTrue(quote.current());
            a.items.removeSlot((short) 1);
            a.items.addItem(stack(10));
            assertFalse(quote.current());
        }
    }

    @Test
    void differentSerialCannotMergeIntoAnExistingStack() {
        try (var ignored = mockItems()) {
            Bag recipient = bag(1);
            Item old = stack(10);
            old.setSN(211);
            recipient.items.addItem(old);
            Item offered = stack(5);
            offered.setSN(222);
            assertNull(Trade.planDelivery(recipient.client, List.of(offered)));
            assertEquals(211, old.getSN());
            assertEquals(10, old.getQuantity());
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
