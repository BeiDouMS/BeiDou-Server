package org.gms.net.server.channel.handlers;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.server.ItemInformationProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ViciousHammerTest {
    private static final short CASH = 7;
    private static final short SLOT = 150; // 扩容装备栏不能截为 byte
    private static final int WEAPON = 1302248;
    private static final Map<String, Integer> TEMPLATE = Map.of("tuc", 8, "cash", 0);

    private final Inventory cash = new Inventory(null, InventoryType.CASH, (short) 24);
    private final Inventory equips = new Inventory(null, InventoryType.EQUIP, (short) 192);
    private final ItemInformationProvider info = mock(ItemInformationProvider.class);
    private final Equip target = new Equip(WEAPON, SLOT, 0);

    @BeforeEach
    void setup() {
        when(info.getEquipStats(WEAPON)).thenReturn(TEMPLATE);
        equips.addItemFromDB(target);
    }

    private Item stock(int id, short slot, int amount) {
        Item item = new Item(id, slot, (short) amount);
        cash.addItemFromDB(item);
        return item;
    }

    private ViciousHammer submit(int id, int slot, int expectedId) {
        return submit(id, slot, expectedId, 0);
    }

    private ViciousHammer submit(int id, int slot, int expectedId, int roll) {
        // short 现金槽 + int 现金 ID 由 UseCashItemHandler 读取，剩余三项按客户端小端编码。
        ByteBuf body = Unpooled.buffer(12);
        try {
            body.writeIntLE(0).writeIntLE(slot).writeIntLE(expectedId);
            return ViciousHammer.apply(new ByteBufInPacket(body), CASH, id, cash, equips, info, 1000L,
                    bound -> {
                        assertEquals(100, bound);
                        assertTrue(roll >= 0 && roll < bound, "rejected attempts must not roll");
                        return roll;
                    });
        } finally {
            body.release();
        }
    }

    @Test
    void bothFormatsConsumeOnlyOneFromSubmittedSlotAndStopAtTwo() {
        Item other = stock(5570000, (short) 1, 3);
        Item chosen = stock(5570000, CASH, 3);
        var first = submit(5570000, SLOT, 0);
        assertNotNull(first);
        assertSame(target, first.target());
        assertEquals(1, first.used());
        assertEquals(1, target.getUpgradeSlots());
        assertEquals(2, chosen.getQuantity());
        assertEquals(2, submit(5570000, SLOT, WEAPON).used());
        assertNull(submit(5570000, SLOT, WEAPON));
        assertEquals(2, target.getVicious());
        assertEquals(2, target.getUpgradeSlots());
        assertEquals(1, chosen.getQuantity());
        assertEquals(3, other.getQuantity());
    }

    @Test
    void replayCannotUseAnotherStack() {
        stock(5570000, CASH, 1);
        Item other = stock(5570000, (short) 2, 1);
        assertNotNull(submit(5570000, SLOT, WEAPON));
        assertNull(cash.getItem(CASH));
        assertNull(submit(5570000, SLOT, WEAPON));
        assertSame(other, cash.getItem((short) 2));
        assertEquals(1, target.getVicious());
        assertEquals(1, target.getUpgradeSlots());
    }

    @Test
    void onlyExactWhitelistedItemAtOriginalSlotIsAccepted() {
        Item other = stock(5570000, (short) 2, 1);
        Item wrong = stock(5570002, CASH, 1);
        assertNull(submit(5570000, SLOT, WEAPON));
        assertNull(submit(5570002, SLOT, WEAPON));
        assertSame(wrong, cash.getItem(CASH));
        assertSame(other, cash.getItem((short) 2));
        Item unknown = stock(5570001, CASH, 1);
        assertNull(submit(5570001, SLOT, WEAPON, -1));
        assertSame(unknown, cash.getItem(CASH));
        stock(5570000, CASH, 0);
        assertNull(submit(5570000, SLOT, WEAPON, -1));
        assertEquals(0, target.getVicious());
    }

    @Test
    void invalidTargetsOrTruncatedBodiesDoNotConsume() {
        Item chosen = stock(5570000, CASH, 1);
        for (int slot : new int[]{0, -1, 1, 193, 65536 + SLOT}) {
            assertNull(submit(5570000, slot, WEAPON, -1));
        }
        assertNull(submit(5570000, SLOT, -1, -1));
        assertNull(submit(5570000, SLOT, WEAPON + 1, -1));
        for (int length : new int[]{0, 8, 11, 13}) {
            ByteBuf body = Unpooled.wrappedBuffer(new byte[length]);
            try {
                assertNull(ViciousHammer.apply(new ByteBufInPacket(body), CASH, 5570000, cash, equips, info, 1000L));
            } finally {
                body.release();
            }
        }
        equips.addItemFromDB(new Item(WEAPON, SLOT, (short) 1));
        assertNull(submit(5570000, SLOT, WEAPON, -1));
        assertSame(chosen, cash.getItem(CASH));
        assertEquals(0, target.getVicious());
    }

    @Test
    void seventyPercentChargesFailedRollsButOnlyCountsSuccesses() {
        Item chosen = stock(5570000, CASH, 5);
        ViciousHammer first = submit(5570000, SLOT, WEAPON, 69);
        assertNotNull(first);
        assertTrue(first.succeeded());
        assertEquals(1, first.used());
        assertEquals(4, chosen.getQuantity());
        for (int roll : new int[]{70, 99}) {
            int before = chosen.getQuantity();
            ViciousHammer failed = submit(5570000, SLOT, WEAPON, roll);
            assertNotNull(failed);
            assertNotNull(failed.payment());
            assertFalse(failed.succeeded());
            assertEquals(-1, failed.used());
            assertEquals(before - 1, chosen.getQuantity());
            assertEquals(1, target.getVicious());
            assertEquals(1, target.getUpgradeSlots());
        }
        assertEquals(2, submit(5570000, SLOT, WEAPON, 0).used());
        assertNull(submit(5570000, SLOT, WEAPON, -1));
        assertEquals(1, chosen.getQuantity());
    }

    @Test
    void blackDragonNecklacesAndNonScrollableFamiliesAreRejectedBeforeRoll() {
        Item chosen = stock(5570000, CASH, 1);
        for (int id : new int[]{1122000, 1122076, 1902000, 1662000, 1672030, 1672031, 1672032}) {
            when(info.getEquipStats(id)).thenReturn(TEMPLATE);
            Equip blocked = new Equip(id, SLOT, 0);
            equips.addItemFromDB(blocked);
            assertNull(submit(5570000, SLOT, id, -1));
            assertEquals(0, blocked.getVicious());
            assertEquals(0, blocked.getUpgradeSlots());
            assertSame(chosen, cash.getItem(CASH));
        }
        int permitted = 1672033;
        when(info.getEquipStats(permitted)).thenReturn(TEMPLATE);
        equips.addItemFromDB(new Equip(permitted, SLOT, 0));
        assertTrue(submit(5570000, SLOT, permitted).succeeded());
    }

    @Test
    void rejectsCashUnscrollableMissingExpiredAndOverflowTargets() {
        Item chosen = stock(5570000, CASH, 1);
        when(info.getEquipStats(WEAPON)).thenReturn(Map.of("cash", 1, "tuc", 8))
                .thenReturn(Map.of("tuc", 0)).thenReturn(null).thenReturn(TEMPLATE);
        for (int i = 0; i < 3; i++) {
            assertNull(submit(5570000, SLOT, WEAPON));
        }
        target.setUpgradeSlots(Byte.MAX_VALUE);
        assertNull(submit(5570000, SLOT, WEAPON));
        target.setUpgradeSlots(0);
        target.setExpiration(1000L);
        assertNull(submit(5570000, SLOT, WEAPON));
        target.setExpiration(-1L);
        chosen.setExpiration(900L);
        assertNull(submit(5570000, SLOT, WEAPON));
        assertSame(chosen, cash.getItem(CASH));
        assertEquals(0, target.getVicious());
        assertEquals(0, target.getUpgradeSlots());
    }

    @Test
    void rechecksBothObjectsIfReplacedDuringValidation() {
        Item original = stock(5570000, CASH, 1);
        Equip replacement = new Equip(WEAPON, SLOT, 5);
        when(info.getEquipStats(WEAPON)).thenAnswer(call -> {
            equips.addItemFromDB(replacement);
            return TEMPLATE;
        }).thenAnswer(call -> {
            stock(5570000, CASH, 1);
            return TEMPLATE;
        });
        assertNull(submit(5570000, SLOT, WEAPON));
        assertSame(original, cash.getItem(CASH));
        assertNull(submit(5570000, SLOT, WEAPON));
        assertNotSame(original, cash.getItem(CASH));
        assertEquals(1, cash.getItem(CASH).getQuantity());
        assertEquals(0, target.getVicious());
        assertEquals(0, replacement.getVicious());
        assertEquals(5, replacement.getUpgradeSlots());
    }
}
