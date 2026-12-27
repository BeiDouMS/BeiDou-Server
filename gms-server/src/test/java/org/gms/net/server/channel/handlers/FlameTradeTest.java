package org.gms.net.server.channel.handlers;

import io.netty.buffer.Unpooled;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.FlameTrade;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.TradeOffer;
import org.gms.client.inventory.manipulator.KarmaManipulator;
import org.gms.net.packet.ByteBufInPacket;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.gms.constants.inventory.ItemConstants.*;
import static org.junit.jupiter.api.Assertions.*;

class FlameTradeTest {
    private static final short SLOT = 150, POS = 166;
    private static final int ID = 5520001;
    private final Inventory bag = new Inventory(null, InventoryType.EQUIP, (short) 192);
    private final Inventory cash = new Inventory(null, InventoryType.CASH, (short) 192);
    private final Equip target = new Equip(1302248, SLOT);
    private final Item scissors = new Item(ID, POS, (short) 12);

    @BeforeEach
    void setup() {
        cash.addItemFromDB(scissors);
        bag.addItemFromDB(target);
    }

    private ScissorUse.Result use(int... body) {
        var buf = Unpooled.buffer();
        for (int value : body) buf.writeIntLE(value);
        return ScissorUse.apply(new ByteBufInPacket(buf), POS, ID, cash, type -> bag,
                id -> 2, System.currentTimeMillis());
    }

    @Test
    void ordinaryAndPlatinumScissorsRequireTheirOwnTemplateUnlessFlameMarked() {
        target.setFlag(UNTRADEABLE);
        for (int kind : new int[]{0, 1, 2, 3}) {
            for (int id : new int[]{5520000, 5520001}) {
                var bagOfTools = new Inventory(null, InventoryType.CASH, (short) 192);
                var tool = new Item(id, POS, (short) 1);
                bagOfTools.addItemFromDB(tool);
                var input = new ByteBufInPacket(Unpooled.buffer().writeIntLE(1).writeIntLE(SLOT).writeIntLE(target.getItemId()));
                var outcome = ScissorUse.apply(input, POS, id, bagOfTools, type -> bag, e -> kind, System.currentTimeMillis());
                boolean expected = (id == 5520000 && kind == 1) || (id == 5520001 && kind == 2);
                assertEquals(expected, outcome != null);
                assertEquals(expected, bagOfTools.getItem(POS) == null);
                target.setFlag(UNTRADEABLE);
            }
        }
    }

    private TradeOffer offer() {
        return TradeOffer.create(bag, target, (short) 1, (byte) 2);
    }

    @Test
    void firstWearBindsThenEachPaidCutPermitsJustOneTransferWithoutRefillingOnReroll() {
        target.setFlag(SHIELD_PROTECTION_MASK);
        FlameTrade.onFlame(target, false);
        assertEquals(10, FlameTrade.remaining(target));
        assertEquals(10, FlameTrade.remaining((Equip) target.copy()));
        assertTrue(target.getFlag() < 0);
        assertNotNull(offer());
        assertTrue(FlameTrade.mayDrop(target));
        assertNull(use(1, SLOT, target.getItemId()));
        assertTrue(FlameTrade.bindOnEquip(target));
        for (int i = 9; i >= 0; i--) {
            assertFalse(FlameTrade.mayDrop(target));
            assertNull(offer());
            assertNotNull(use(1, SLOT, target.getItemId()));
            assertNull(use(1, SLOT, target.getItemId()));
            assertEquals(i, FlameTrade.remaining(target));
            assertTrue(KarmaManipulator.hasKarmaFlag(target));
            assertFalse(FlameTrade.mayDrop(target));
            TradeOffer offer = offer();
            assertNotNull(offer);
            var incoming = (Equip) offer.item();
            KarmaManipulator.toggleKarmaFlagToUntradeable(incoming);
            assertFalse(FlameTrade.transferable(incoming));
            assertEquals(i, FlameTrade.remaining(incoming));
            assertEquals(SHIELD_PROTECTION_MASK, incoming.getFlag() & SHIELD_PROTECTION_MASK);
            target.setFlag(incoming.getFlag());
            assertFalse(offer.current());
            FlameTrade.onFlame(target, false);
            assertEquals(i, FlameTrade.remaining(target));
        }
        assertNull(use(1, SLOT, target.getItemId()));
        assertEquals(2, scissors.getQuantity());
    }

    @Test
    void wrongIdStaleSlotLegacyBodyOrLockedStateCannotPayForMarkedEquipment() {
        FlameTrade.onFlame(target, false);
        FlameTrade.bindOnEquip(target);
        assertNull(use(1, SLOT, target.getItemId() + 1));
        assertNull(use(1, SLOT + 65536, target.getItemId()));
        assertNull(use(1, SLOT));
        assertNull(use(1, SLOT, target.getItemId(), 0));
        assertNull(use(257, SLOT, target.getItemId()));
        short before = target.getFlag();
        for (int flag : new int[]{LOCK, SANDBOX, ACCOUNT_SHARING, MERGE_UNTRADEABLE}) {
            target.setFlag((short) (before | flag));
            assertNull(use(1, SLOT, target.getItemId()));
            assertEquals(10, FlameTrade.remaining(target));
        }
        target.setFlag(before);
        scissors.setExpiration(1);
        assertNull(use(1, SLOT, target.getItemId()));
        assertEquals(12, scissors.getQuantity());
    }

    @Test
    void legacyAndNativeTemplateRestrictionsRemainSeparate() {
        FlameTrade.onFlame(target, true);
        assertEquals(-1, FlameTrade.remaining(target));
        for (int flag : new int[]{LOCK, SANDBOX, ACCOUNT_SHARING, MERGE_UNTRADEABLE, UNTRADEABLE, KARMA_EQP, 0xF000}) {
            target.setFlag((short) flag);
            FlameTrade.onFlame(target, false);
            assertEquals(-1, FlameTrade.remaining(target));
        }
        target.setFlag(UNTRADEABLE);
        assertNotNull(use(1, SLOT));
        assertTrue(KarmaManipulator.hasKarmaFlag(target));
        assertEquals(-1, FlameTrade.remaining(target));
        assertEquals(11, scissors.getQuantity());
    }

    @Test
    void reequippingConsumesUnusedPermissionWithoutRefundingTheCut() {
        FlameTrade.onFlame(target, false);
        FlameTrade.bindOnEquip(target);
        assertNotNull(use(1, SLOT, target.getItemId()));
        assertTrue(FlameTrade.bindOnEquip(target));
        assertFalse(KarmaManipulator.hasKarmaFlag(target));
        assertEquals(9, FlameTrade.remaining(target));
        assertNull(offer());
    }
}
