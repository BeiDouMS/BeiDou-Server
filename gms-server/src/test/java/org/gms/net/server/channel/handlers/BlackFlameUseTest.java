package org.gms.net.server.channel.handlers;

import io.netty.buffer.Unpooled;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.NirvanaFlame;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.net.server.channel.handlers.FlameRollHandler.Candidate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.gms.net.server.channel.handlers.BlackFlameUse.*;
import static org.junit.jupiter.api.Assertions.*;

class BlackFlameUseTest {
    private static final short SLOT = 150, MATERIAL = 166, TICKET = 32456;
    private static final Key KEY = new Key(MATERIAL, 2048753, SLOT, TICKET);
    private static final Candidate NEW = new Candidate(
            NirvanaFlame.fromRoll(Map.of("ndex", 6, "nwatk", 13, "nallStat", 4)), (short) 7);
    private final Inventory bag = new Inventory(null, InventoryType.EQUIP, (short) 192);
    private final Inventory use = new Inventory(null, InventoryType.USE, (short) 192);
    private final Equip equip = new Equip(1302248, SLOT);
    private final Item flame = new Item(KEY.cashId(), MATERIAL, (short) 2);
    private final Session session = new Session(id -> false);
    private int rolls;
    private int deductions;

    @BeforeEach
    void prepare() {
        bag.addItemFromDB(equip);
        use.addItemFromDB(flame);
    }

    private Result pay(Key key) {
        return session.request(key, PAY, bag, use, equip, () -> {
            rolls++;
            return NEW;
        }, cost -> deductions++);
    }

    private Result choose(Key key, byte mode) {
        return session.request(key, mode, bag, null, equip, () -> fail("unexpected reroll"),
                cost -> fail("unexpected payment"));
    }

    @Test
    void lastFlameAllowsOneApplyAndNoFurtherPaymentsWithSameTicket() {
        flame.setQuantity((short) 1);
        equip.getNirvanaFlame().setNstr((short) 32);
        var old = FlameRollHandler.current(equip);
        var result = pay(KEY);
        assertTrue(result.ok());
        assertEquals(old, result.before());
        assertEquals(NEW, result.after());
        assertNull(use.getItem(MATERIAL));
        assertEquals(old, FlameRollHandler.current(equip));
        assertEquals(-1, org.gms.client.inventory.FlameTrade.remaining(equip));
        assertTrue(choose(KEY, APPLY).ok());
        assertEquals(10, org.gms.client.inventory.FlameTrade.remaining(equip));
        assertEquals(NEW, FlameRollHandler.current(equip));
        assertFalse(choose(KEY, APPLY).ok());
        assertFalse(choose(KEY, KEEP).ok());
        use.addItemFromDB(new Item(KEY.cashId(), MATERIAL, (short) 2));
        assertFalse(pay(KEY).ok());
        assertEquals(1, rolls);
        assertEquals(1, deductions);
        assertEquals(2, use.getItem(MATERIAL).getQuantity());
    }

    @Test
    void keepOldConsumesCandidateButNeverChangesFlameOrChargesAgain() {
        equip.setSpark(11);
        equip.getNirvanaFlame().setNacc((short) 15);
        var old = FlameRollHandler.current(equip);
        assertTrue(pay(KEY).ok());
        assertFalse(pay(KEY).ok());
        assertTrue(choose(KEY, KEEP).ok());
        assertEquals(-1, org.gms.client.inventory.FlameTrade.remaining(equip));
        assertFalse(choose(KEY, APPLY).ok());
        assertFalse(pay(KEY).ok());
        assertEquals(old, FlameRollHandler.current(equip));
        assertEquals(1, flame.getQuantity());
        assertEquals(1, rolls);
    }

    @Test
    void modesAndIdentityMustMatchThePaidRequestAndConnection() {
        assertFalse(choose(KEY, APPLY).ok());
        assertTrue(pay(KEY).ok());
        assertFalse(choose(KEY, (byte) 0).ok());
        assertFalse(choose(KEY, (byte) 4).ok());
        assertFalse(choose(new Key(MATERIAL, 2048748, SLOT, TICKET), APPLY).ok());
        assertFalse(choose(new Key((short) 1, KEY.cashId(), SLOT, TICKET), APPLY).ok());
        assertFalse(choose(new Key(MATERIAL, KEY.cashId(), (short) 1, TICKET), KEEP).ok());
        assertFalse(choose(new Key(MATERIAL, KEY.cashId(), SLOT, (short) 1), APPLY).ok());
        assertFalse(new Session(id -> false).request(KEY, APPLY, bag, null, equip, () -> fail(), cost -> fail()).ok());
        assertEquals(-1, org.gms.client.inventory.FlameTrade.remaining(equip));
        assertTrue(choose(KEY, APPLY).ok());
        assertEquals(10, org.gms.client.inventory.FlameTrade.remaining(equip));
        assertEquals(NEW, FlameRollHandler.current(equip));
    }

    @Test
    void changesToAnyFlameFieldOrSwappedEquipmentInvalidatePaidCandidate() {
        assertTrue(pay(KEY).ok());
        equip.getNirvanaFlame().setNallStat((short) 5);
        assertFalse(choose(KEY, APPLY).ok());
        assertEquals(5, equip.getNirvanaFlame().getNallStat());
        equip.getNirvanaFlame().setNallStat((short) 0);
        assertFalse(choose(KEY, APPLY).ok());
        Key second = new Key(MATERIAL, KEY.cashId(), SLOT, (short) 2);
        assertTrue(pay(second).ok());
        var swapped = new Equip(equip.getItemId(), SLOT);
        bag.addItemFromDB(swapped);
        assertFalse(session.request(second, APPLY, bag, null, swapped, () -> fail(), cost -> fail()).ok());
        assertEquals(0, swapped.getSpark());
        assertEquals(0, equip.getSpark());
    }

    @Test
    void onlyNewestPaymentRemainsAndBadRequestsCannotEraseIt() {
        assertTrue(pay(KEY).ok());
        var second = new Key(MATERIAL, KEY.cashId(), SLOT, (short) 3);
        assertTrue(pay(second).ok());
        assertFalse(choose(KEY, APPLY).ok());
        assertFalse(pay(new Key(MATERIAL, KEY.cashId(), SLOT, (short) 4)).ok());
        assertTrue(choose(second, APPLY).ok());
        assertEquals(2, deductions);
        assertEquals(2, rolls);
    }

    @Test
    void illegalMaterialTargetOrFailedGenerationNeverCostsAnything() {
        assertFalse(pay(new Key(MATERIAL, 2048716, SLOT, TICKET)).ok());
        assertFalse(pay(new Key(MATERIAL, 5064502, SLOT, TICKET)).ok());
        assertFalse(pay(new Key(MATERIAL, 2048748, SLOT, TICKET)).ok());
        assertFalse(pay(new Key(MATERIAL, KEY.cashId(), SLOT, (short) 0)).ok());
        assertFalse(pay(new Key(MATERIAL, KEY.cashId(), (short) 0, TICKET)).ok());
        assertFalse(session.request(KEY, PAY, bag, use, equip, () -> null, cost -> fail()).ok());
        assertEquals(0, rolls);
        assertEquals(0, deductions);
        assertEquals(2, flame.getQuantity());
        assertTrue(pay(KEY).ok());
    }

    @Test
    void cashVariantMustComeFromItsActualBag() {
        var cash = new Inventory(null, InventoryType.CASH, (short) 192);
        var key = new Key(MATERIAL, 5064501, SLOT, TICKET);
        cash.addItemFromDB(new Item(key.cashId(), MATERIAL, (short) 1));
        assertFalse(pay(key).ok());
        assertTrue(session.request(key, PAY, bag, cash, equip, () -> NEW, cost -> deductions++).ok());
        assertNull(cash.getItem(MATERIAL));
        assertTrue(choose(key, APPLY).ok());
        assertEquals(1, deductions);
        assertEquals(NEW, FlameRollHandler.current(equip));
    }

    @Test
    void onlySuccessfulPaymentCarriesTwoCompactStrings() {
        Result preview = pay(KEY);
        var bytes = packet(SLOT, TICKET, PAY, preview).getBytes();
        var reader = new ByteBufInPacket(Unpooled.wrappedBuffer(bytes));
        assertEquals(SendOpcode.ENHANCE_RESULT.getValue(), reader.readShort());
        assertEquals(24, reader.readByte());
        assertEquals(1, reader.readByte());
        assertEquals(SLOT, reader.readShort());
        assertEquals(TICKET, reader.readShort());
        assertEquals(PAY, reader.readByte());
        assertEquals("无", reader.readString());
        assertEquals("敏+6 物攻+13 全属+4%", reader.readString());
        assertEquals(0, reader.available());
        assertEquals(9, packet(SLOT, TICKET, APPLY, choose(KEY, APPLY)).getBytes().length);
        assertEquals(9, packet(SLOT, TICKET, KEEP, choose(KEY, KEEP)).getBytes().length);
        assertEquals(9, packet(SLOT, TICKET, PAY, pay(KEY)).getBytes().length);
    }
}
