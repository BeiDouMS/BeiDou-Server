package org.gms.net.server.channel.handlers;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.gms.client.Client;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ModifyInventory;
import org.gms.constants.id.ItemId;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.net.server.channel.handlers.ItemRewardHandler.Offer;
import org.gms.net.server.channel.handlers.ItemRewardHandler.Prize;
import org.gms.net.server.channel.handlers.ItemRewardHandler.Request;
import org.gms.net.server.channel.handlers.ItemRewardHandler.Result;
import org.gms.server.ItemInformationProvider.RewardItem;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 使用真实背包、道具及小端网络包。奖励模板通过工厂提供，不加载游戏资源、数据库或服务。 */
class ItemRewardHandlerTest {
    private static final int BOX = 2029001;
    private static final int REWARD = 4000001;
    private static final short SLOT = 192;
    private static final Request REQUEST = new Request(SLOT, BOX);
    private final Inventory use = new Inventory(null, InventoryType.USE, SLOT);
    private final Inventory target = new Inventory(null, InventoryType.ETC, (short) 2);
    private final Item box = put(use, SLOT, BOX, 1);

    private static Item put(Inventory inv, int slot, int id, int quantity) {
        Item item = new Item(id, (short) slot, (short) quantity);
        inv.addItemAt((short) slot, item);
        return item;
    }

    // 真实 Item.setFlag 会加载全局资源表。这里仅替换标志读写，数量、格位和背包保持真实。
    private static final class FlagItem extends Item {
        private short value;

        FlagItem(int slot, int count, short flags) {
            super(REWARD, (short) slot, (short) count);
            value = flags;
        }

        @Override public short getFlag() { return value; }
        @Override public void setFlag(short flags) { value = flags; }
    }

    private static Prize prize(int id, int count) {
        return new Prize(id, count, 10, -1, (short) 0, () -> new Item(id, (short) 0, (short) 1));
    }

    private Result claim(int count) {
        return ItemRewardHandler.exchange(use, REQUEST, box, target, prize(REWARD, count), () -> true, ignored -> {});
    }

    @Test void sixBytesPreserveExpandedSlotsAndPermitOtherConsumeBoxes() {
        ByteBuf data = Unpooled.buffer();
        try {
            var input = new ByteBufInPacket(data);
            data.writeShortLE(SLOT).writeIntLE(BOX);
            assertEquals(REQUEST, ItemRewardHandler.read(input));
            data.clear().writeShortLE(128).writeIntLE(2439999);
            assertEquals(new Request((short) 128, 2439999), ItemRewardHandler.read(input));
            data.clear().writeShortLE(-1).writeIntLE(BOX);
            assertNull(ItemRewardHandler.read(input));
            data.clear().writeShortLE(1).writeIntLE(5000000);
            assertNull(ItemRewardHandler.read(input));
            data.clear().writeShortLE(SLOT).writeIntLE(BOX).writeByte(0);
            assertNull(ItemRewardHandler.read(input));
            data.clear().writeShortLE(SLOT);
            assertNull(ItemRewardHandler.read(input));
        } finally {
            data.release();
        }
    }

    @Test void malformedBusyAndDisconnectedRequestsUnlockExactlyOnce() {
        Client client = mock(Client.class);
        var handler = new ItemRewardHandler();
        ByteBuf data = Unpooled.buffer();
        try {
            var input = new ByteBufInPacket(data);
            handler.handlePacket(input, client);
            when(client.tryacquireClient()).thenReturn(false, true);
            data.writeShortLE(SLOT).writeIntLE(BOX);
            handler.handlePacket(input, client);
            data.clear().writeShortLE(SLOT).writeIntLE(BOX);
            handler.handlePacket(input, client);
            verify(client, times(3)).enableActions();
            verify(client, times(2)).tryacquireClient();
            verify(client).releaseClient();
            verify(client).getPlayer();
        } finally {
            data.release();
        }
    }

    @Test void weightedSelectionHonoursEdgesWithoutReroll() {
        var first = new RewardItem();
        first.prob = 2;
        var last = new RewardItem();
        last.prob = 3;
        var table = List.of(first, new RewardItem(), last);
        assertSame(first, ItemRewardHandler.select(table, 0));
        assertSame(first, ItemRewardHandler.select(table, 1));
        assertSame(last, ItemRewardHandler.select(table, 2));
        assertSame(last, ItemRewardHandler.select(table, 4));
        assertNull(ItemRewardHandler.select(table, 5));
        assertNull(ItemRewardHandler.select(List.of(), 0));
    }

    @Test void usesOnlyInitiatingStackAndPublishesExactDeltas() {
        Item other = put(use, 1, BOX, 7);
        box.setQuantity((short) 2);
        Item old = put(target, 1, REWARD, 8);
        List<ModifyInventory> updates = new ArrayList<>();
        assertEquals(Result.GRANTED, ItemRewardHandler.exchange(use, REQUEST, box, target,
                prize(REWARD, 9), () -> true, updates::addAll));
        assertEquals(7, other.getQuantity());
        assertEquals(1, box.getQuantity());
        assertEquals(10, old.getQuantity());
        assertEquals(7, target.getItem((short) 2).getQuantity());
        assertEquals(3, updates.size());
        assertEquals(1, updates.getLast().getMode());
        assertEquals(SLOT, updates.getLast().getPosition());
        assertEquals(1, updates.getLast().getQuantity());
    }

    @Test void fullBagDoesNotPartiallyFillStacksOrConsumeBox() {
        Item existing = put(target, 1, REWARD, 8);
        put(target, 2, REWARD + 1, 1);
        assertEquals(Result.FULL, claim(3));
        assertEquals(8, existing.getQuantity());
        assertSame(box, use.getItem(SLOT));
        assertEquals(Result.GRANTED, claim(2));
        assertEquals(10, existing.getQuantity());
        assertNull(use.getItem(SLOT));
    }

    @Test void neitherBoundNorTimedStacksAreOverwritten() {
        Item bound = new FlagItem(1, 2, ItemConstants.UNTRADEABLE);
        target.addItemAt((short) 1, bound);
        Item timed = put(target, 2, REWARD, 3);
        timed.setExpiration(Long.MAX_VALUE);
        assertEquals(Result.FULL, claim(1));
        assertEquals(2, bound.getQuantity());
        assertEquals(3, timed.getQuantity());
        assertEquals(Long.MAX_VALUE, timed.getExpiration());
        assertEquals(1, box.getQuantity());
    }

    @Test void staleReferenceInvalidCountAndSpaceRejectionLeaveInventoryUnchanged() {
        assertEquals(Result.INVALID, claim(0));
        assertEquals(Result.INVALID, claim(-1));
        assertEquals(Result.FULL, ItemRewardHandler.exchange(use, REQUEST, box, target, prize(REWARD, 1),
                () -> false, ignored -> fail("must not publish")));
        Item replacement = put(use, SLOT, BOX, 1);
        assertEquals(Result.INVALID, claim(1));
        assertSame(replacement, use.getItem(SLOT));
        assertEquals(1, replacement.getQuantity());
        assertTrue(target.list().isEmpty());
    }

    @Test void missingSecondTemplateDoesNotLeaveTheFirstGrantBehind() {
        AtomicInteger created = new AtomicInteger();
        Prize invalid = new Prize(REWARD, 2, 1, -1, (short) 0, () -> created.incrementAndGet() == 1
                ? new Item(REWARD, (short) 0, (short) 1) : null);
        assertEquals(Result.INVALID, ItemRewardHandler.exchange(use, REQUEST, box, target,
                invalid, () -> true, ignored -> fail("must not publish")));
        assertTrue(target.list().isEmpty());
        assertEquals(1, box.getQuantity());
    }

    @Test void insertionExceptionRollsBackAllNewSlots() {
        Inventory rejecting = new Inventory(null, InventoryType.ETC, (short) 2) {
            @Override public void addItemAt(short slot, Item item) {
                super.addItemAt(slot, item);
                if (slot == 2) throw new IllegalStateException("second insert");
            }
        };
        assertThrows(IllegalStateException.class, () -> ItemRewardHandler.exchange(use, REQUEST, box, rejecting,
                prize(REWARD, 12), () -> true, ignored -> fail("must not publish")));
        assertTrue(rejecting.list().isEmpty());
        assertEquals(1, box.getQuantity());
    }

    @Test void sameInventoryMayReceiveARewardAndRemoveTheSourceSlot() {
        int potion = 2000001;
        List<ModifyInventory> changes = new ArrayList<>();
        assertEquals(Result.GRANTED, ItemRewardHandler.exchange(use, REQUEST, box, use,
                prize(potion, 15), () -> true, changes::addAll));
        assertEquals(15, use.countById(potion));
        assertNull(use.getItem(SLOT));
        assertEquals(3, changes.getLast().getMode());
        assertEquals(SLOT, changes.getLast().getPosition());
    }

    @Test void petsAndLinkedItemsCannotBecomeOrdinaryItemsOrTakeTheBox() {
        for (int id : new int[]{5000000, 5000999, 1662000, ItemId.WEDDING_RING_GOLDEN,
                ItemId.ENGAGEMENT_RING_GOLDEN, ItemId.NEW_YEARS_CARD_RECEIVED}) {
            Inventory bag = new Inventory(null, ItemConstants.getInventoryType(id), (short) 2);
            assertEquals(Result.INVALID, ItemRewardHandler.exchange(use, REQUEST, box, bag, prize(id, 1),
                    () -> fail("must reject before capacity or creation"), ignored -> fail("must not publish")));
            assertTrue(bag.list().isEmpty());
            assertSame(box, use.getItem(SLOT));
            assertEquals(1, box.getQuantity());
        }
    }

    @Test void starsAndBulletsAreSeparateWholeStacksWithinOneSlotLimit() {
        box.setQuantity((short) 2);
        for (int id : new int[]{2070000, 2330000}) {
            int slot = id == 2070000 ? 1 : 3;
            Item previous = put(use, slot, id, 2);
            assertEquals(Result.INVALID, ItemRewardHandler.exchange(use, REQUEST, box, use, prize(id, 11),
                    () -> true, ignored -> fail("over capacity")));
            assertSame(box, use.getItem(SLOT));
            assertEquals(2, use.countById(id));
            assertEquals(Result.GRANTED, ItemRewardHandler.exchange(use, REQUEST, box, use, prize(id, 10),
                    () -> true, ignored -> {}));
            assertEquals(2, previous.getQuantity());
            assertEquals(10, use.getItem((short) (slot + 1)).getQuantity());
        }
        assertNull(use.getItem(SLOT));
    }

    @Test void ammoCannotTopUpAnExistingStackWhenThereIsNoFreeSlot() {
        int id = 2070000;
        Inventory bag = new Inventory(null, InventoryType.USE, (short) 2);
        Item source = put(bag, 1, BOX, 1);
        Item previous = put(bag, 2, id, 2);
        assertEquals(Result.FULL, ItemRewardHandler.exchange(bag, new Request((short) 1, BOX), source,
                bag, prize(id, 5), () -> true, ignored -> fail("must not publish")));
        assertSame(source, bag.getItem((short) 1));
        assertEquals(1, source.getQuantity());
        assertEquals(2, previous.getQuantity());
    }

    @Test void accountSharedRewardsKeepTheirFlagAndOnlyMergeIntoEquivalentStacks() {
        Inventory bag = new Inventory(null, InventoryType.ETC, (short) 4);
        Item plain = put(bag, 1, REWARD, 1);
        Item shared = new FlagItem(2, 8, ItemConstants.ACCOUNT_SHARING);
        bag.addItemAt((short) 2, shared);
        Item gift = new FlagItem(3, 1, ItemConstants.ACCOUNT_SHARING);
        bag.addItemAt((short) 3, gift);
        gift.setGiftFrom("friend");
        Prize reward = new Prize(REWARD, 5, 10, -1, ItemConstants.ACCOUNT_SHARING,
                () -> new FlagItem(0, 1, (short) 0));
        List<ModifyInventory> changes = new ArrayList<>();
        assertEquals(Result.GRANTED, ItemRewardHandler.exchange(use, REQUEST, box, bag, reward,
                () -> true, changes::addAll));
        assertEquals(1, plain.getQuantity());
        assertEquals(10, shared.getQuantity());
        assertEquals(1, gift.getQuantity());
        assertEquals(3, bag.getItem((short) 4).getQuantity());
        assertEquals(ItemConstants.ACCOUNT_SHARING, bag.getItem((short) 4).getFlag());
        assertEquals(4, changes.get(1).getPosition());
        assertEquals(3, changes.get(1).getQuantity());
        assertNull(use.getItem(SLOT));
    }

    @Test void accountSharingDoesNotEraseExistingTemplateFlags() {
        Prize reward = new Prize(REWARD, 1, 1, -1, ItemConstants.ACCOUNT_SHARING,
                () -> new FlagItem(0, 1, ItemConstants.UNTRADEABLE));
        assertEquals(Result.GRANTED, ItemRewardHandler.exchange(use, REQUEST, box, target, reward,
                () -> true, ignored -> {}));
        assertEquals(ItemConstants.ACCOUNT_SHARING | ItemConstants.UNTRADEABLE, target.getItem((short) 1).getFlag());
    }

    private static RewardItem row(int id, int count, int weight) {
        RewardItem row = new RewardItem();
        row.itemid = id;
        row.quantity = (short) count;
        row.prob = weight;
        return row;
    }

    @Test void anyUnplaceableRewardBlocksBeforeRollingWithoutPartialMerges() {
        Item partial = put(target, 1, REWARD, 8);
        Item timed = put(target, 2, REWARD, 1);
        timed.setExpiration(Long.MAX_VALUE);
        var possible = row(2000001, 1, 100);
        var blocked = row(REWARD, 3, 1);
        var result = ItemRewardHandler.draw(use, REQUEST, box, null, List.of(possible, blocked),
                r -> new Offer(r == possible ? use : target, prize(r.itemid, r.quantity), false),
                p -> true, n -> fail("inventory cannot filter the roll"), changes -> fail("nothing to send"));
        assertEquals(Result.FULL, result.result());
        assertNull(result.reward());
        assertSame(box, use.getItem(SLOT));
        assertEquals(8, partial.getQuantity());
        assertEquals(1, timed.getQuantity());
        assertEquals(0, use.countById(possible.itemid));
    }

    @Test void uniqueRewardsCheckOwnedEquippedAndMultipleCopiesBeforeRoll() {
        var worn = new Inventory(null, InventoryType.EQUIPPED, (short) 24);
        var equips = new Inventory(null, InventoryType.EQUIP, (short) 4);
        put(worn, -1, 1002000, 1);
        put(target, 1, REWARD, 1);
        for (RewardItem blocked : List.of(row(1002000, 1, 1), row(REWARD, 1, 1), row(REWARD + 1, 2, 1))) {
            var result = ItemRewardHandler.draw(use, REQUEST, box, worn, List.of(row(2000001, 1, 3), blocked),
                    r -> r == blocked ? new Offer(r.itemid == 1002000 ? equips : target,
                            prize(r.itemid, r.quantity), true) : new Offer(use, prize(r.itemid, 1), false),
                    p -> true, n -> fail("unique prize cannot be skipped"), changes -> fail("no grant"));
            assertEquals(Result.FULL, result.result());
            assertSame(box, use.getItem(SLOT));
            assertEquals(1, box.getQuantity());
        }
    }

    @Test void positiveLinkedRewardRejectsTableInsteadOfRerolling() {
        var result = ItemRewardHandler.draw(use, REQUEST, box, null,
                List.of(row(REWARD, 1, 2), row(5000000, 1, 1)),
                r -> new Offer(target, prize(r.itemid, r.quantity), false), p -> true,
                n -> fail("no reroll"), changes -> fail("no grant"));
        assertEquals(Result.INVALID, result.result());
        assertSame(box, use.getItem(SLOT));
        assertTrue(target.list().isEmpty());
    }

    @Test void alternativesShareOneFreeSlotAndResolveNeitherDisabledRowsNorUnselectedEquipmentInstances() {
        var equips = new Inventory(null, InventoryType.EQUIP, (short) 1);
        put(target, 2, REWARD + 5, 1);
        var disabled = row(5000000, 1, 0);
        var chosen = row(REWARD, 7, 3);
        var rows = List.of(disabled, row(1002000, 1, 2), row(REWARD + 1, 8, 5), chosen);
        AtomicInteger draws = new AtomicInteger();
        var result = ItemRewardHandler.draw(use, REQUEST, box, null, rows, r -> {
            assertNotSame(disabled, r);
            if (r.itemid == 1002000) return new Offer(equips, new Prize(r.itemid, 1, 1, -1, (short) 0,
                    () -> fail("preflight must not create an equip")), false);
            return new Offer(target, prize(r.itemid, r.quantity), false);
        }, p -> true, bound -> {
            assertEquals(10, bound);
            draws.incrementAndGet();
            return 7;
        }, changes -> {});
        assertEquals(Result.GRANTED, result.result());
        assertSame(chosen, result.reward());
        assertEquals(1, draws.get());
        assertEquals(7, target.countById(REWARD));
        assertTrue(equips.list().isEmpty());
        assertNull(use.getItem(SLOT));
    }

    @Test void concurrentRequestsCannotRedeemOneBoxTwice() throws Exception {
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var claims = new ArrayList<Future<Result>>();
            for (int i = 0; i < 2; i++) {
                claims.add(pool.submit(() -> {
                    ready.countDown();
                    assertTrue(start.await(5, TimeUnit.SECONDS));
                    return claim(4);
                }));
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            List<Result> results = List.of(claims.get(0).get(5, TimeUnit.SECONDS), claims.get(1).get(5, TimeUnit.SECONDS));
            assertTrue(results.containsAll(List.of(Result.GRANTED, Result.INVALID)));
        }
        assertNull(use.getItem(SLOT));
        assertEquals(4, target.countById(REWARD));
    }
}
