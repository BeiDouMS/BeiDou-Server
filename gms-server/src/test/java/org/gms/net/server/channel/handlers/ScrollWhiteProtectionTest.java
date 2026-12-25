package org.gms.net.server.channel.handlers;

import io.netty.buffer.Unpooled;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ModifyInventory;
import org.gms.constants.id.ItemId;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.packet.ByteBufInPacket;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ScrollWhiteProtectionTest {
    private static final int SCROLL = 2040001;
    private static final int HELMET = 1002000;
    private static final long NOW = 10_000;
    private static final short LAST = 192;
    private final Inventory use = new Inventory(null, InventoryType.USE, LAST);

    private Item put(int slot, int id, int count) {
        Item item = new Item(id, (short) slot, (short) count);
        use.addItemAt((short) slot, item);
        return item;
    }

    @Test void acceptsOnlyTenByteRequestsWithKnownFlagsAndValidSlots() {
        var bytes = Unpooled.buffer();
        try {
            var packet = new ByteBufInPacket(bytes);
            bytes.writeIntLE(123).writeShortLE(LAST).writeShortLE(-10).writeShortLE(3);
            assertEquals(new ScrollHandler.Request(LAST, (short) -10, true), ScrollHandler.read(packet));
            bytes.clear().writeIntLE(123).writeShortLE(128).writeShortLE(LAST).writeShortLE(1);
            assertEquals(new ScrollHandler.Request((short) 128, LAST, false), ScrollHandler.read(packet));
            bytes.clear().writeIntLE(123).writeShortLE(128).writeShortLE(LAST).writeShortLE(258);
            assertNull(ScrollHandler.read(packet));
            bytes.clear().writeIntLE(123).writeShortLE(1).writeShortLE(0).writeShortLE(2);
            assertNull(ScrollHandler.read(packet));
            bytes.clear().writeIntLE(123).writeShortLE(-1).writeShortLE(-5).writeShortLE(0);
            assertNull(ScrollHandler.read(packet));
            bytes.clear().writeLongLE(0);
            assertNull(ScrollHandler.read(packet));
            bytes.writeShortLE(0).writeByte(0);
            assertNull(ScrollHandler.read(packet));
        } finally {
            bytes.release();
        }
    }

    @Test void missingExpiredAndEmptyWhiteScrollNeverDowngradeProtection() {
        Item source = put(LAST, SCROLL, 1);
        assertNull(ScrollHandler.protection(use, SCROLL, true, false, NOW));
        put(1, ItemId.WHITE_SCROLL, 0);
        put(2, ItemId.WHITE_SCROLL, 1).setExpiration(NOW);
        assertNull(ScrollHandler.protection(use, SCROLL, true, false, NOW));
        assertSame(source, use.getItem(LAST));
        assertEquals(1, source.getQuantity());
        var ordinary = ScrollHandler.protection(use, SCROLL, false, false, NOW);
        assertFalse(ordinary.active());
        assertNull(ordinary.payment());
    }

    @Test void safetyShieldProtectsWithoutNeedingOrSpendingWhiteScroll() {
        assertTrue(ScrollHandler.protection(use, SCROLL, true, true, NOW).active());
        Item white = put(1, ItemId.WHITE_SCROLL, 1);
        for (boolean requested : new boolean[]{false, true}) {
            var plan = ScrollHandler.protection(use, SCROLL, requested, true, NOW);
            assertTrue(plan.active());
            assertNull(plan.payment());
        }
        assertEquals(1, white.getQuantity());
    }

    @Test void cleanSlateAndSlotFreeModifiersDoNotChargeWhiteScroll() {
        put(1, ItemId.WHITE_SCROLL, 1);
        for (int id : new int[]{ItemId.CLEAN_SLATE_1, ItemId.SPIKES_SCROLL, ItemId.COLD_PROTECTION_SCROLl}) {
            assertNull(ScrollHandler.protection(use, id, true, false, NOW).payment());
        }
    }

    @Test void consumesOnlyOriginalScrollAndFirstLiveWhiteStack() {
        Item same = put(1, SCROLL, 3);
        Item expired = put(2, ItemId.WHITE_SCROLL, 1);
        expired.setExpiration(NOW - 1);
        Item live = put(128, ItemId.WHITE_SCROLL, 2);
        Item other = put(191, ItemId.WHITE_SCROLL, 7);
        Item source = put(LAST, SCROLL, 1);
        var plan = ScrollHandler.protection(use, SCROLL, true, false, NOW);
        assertTrue(plan.active());
        assertSame(live, plan.payment());
        var changes = new ArrayList<ModifyInventory>();
        ScrollHandler.consume(use, plan.payment(), changes);
        ScrollHandler.consume(use, source, changes);
        assertEquals(1, expired.getQuantity());
        assertEquals(3, same.getQuantity());
        assertEquals(7, other.getQuantity());
        assertNull(use.getItem(LAST));
        assertEquals(1, live.getQuantity());
        assertEquals(1, changes.get(0).getMode());
        assertEquals(128, changes.get(0).getPosition());
        assertEquals(3, changes.get(1).getMode());
        assertEquals(LAST, changes.get(1).getPosition());
    }

    @Test void sameIdReplacementWrongPositionEmptyAndExpiryInvalidateOriginalObject() {
        Item source = put(LAST, SCROLL, 1);
        assertTrue(ScrollHandler.original(use, LAST, source, NOW));
        Item swapped = put(LAST, SCROLL, 1);
        assertFalse(ScrollHandler.original(use, LAST, source, NOW));
        swapped.setPosition((short) 1);
        assertFalse(ScrollHandler.original(use, LAST, swapped, NOW));
        swapped.setPosition(LAST);
        swapped.setExpiration(NOW);
        assertFalse(ScrollHandler.original(use, LAST, swapped, NOW));
        swapped.setExpiration(NOW + 1);
        assertTrue(ScrollHandler.original(use, LAST, swapped, NOW));
        swapped.setQuantity((short) 0);
        assertFalse(ScrollHandler.original(use, LAST, swapped, NOW));
    }

    @Test void rejectsOtherItemsAndNoEffectScrollEvenIfTypeDigitsMatch() {
        var stats = Map.of("success", 60, "STR", 1);
        for (int id : new int[]{2000000, ItemId.WHITE_SCROLL, 2531000, 2048400, 2048716, 2614000}) {
            int matching = 1_000_000 + ((id / 100) % 100) * 10_000;
            assertFalse(ScrollHandler.applicable(id, matching, 5, (short) 0, stats));
        }
        assertFalse(ScrollHandler.applicable(SCROLL, HELMET, 5, (short) 0, null));
        assertFalse(ScrollHandler.applicable(SCROLL, HELMET, 5, (short) 0, Map.of("success", 60)));
        assertFalse(ScrollHandler.applicable(SCROLL, HELMET, 5, (short) 0, Map.of("success", 0, "STR", 1)));
        assertFalse(ScrollHandler.applicable(SCROLL, HELMET, 0, (short) 0, stats));
        assertFalse(ScrollHandler.applicable(SCROLL, 1012000, 5, (short) 0, stats));
        assertFalse(ScrollHandler.applicable(ItemId.SPIKES_SCROLL, 1072000, 5, ItemConstants.SPIKES, stats));
        assertTrue(ScrollHandler.applicable(SCROLL, HELMET, 5, (short) 0, stats));
        assertTrue(ScrollHandler.applicable(ItemId.CLEAN_SLATE_1, HELMET, 0, (short) 0, Map.of("success", 1)));
        assertTrue(ScrollHandler.applicable(ItemId.CHAOS_SCROll_60, HELMET, 1, (short) 0, Map.of("success", 60)));
        assertTrue(ScrollHandler.applicable(2048000, 1802000, 1, (short) 0, Map.of("success", 60, "Speed", 1)));
    }
}
