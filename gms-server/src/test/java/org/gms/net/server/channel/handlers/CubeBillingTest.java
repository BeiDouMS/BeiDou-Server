package org.gms.net.server.channel.handlers;

import io.netty.buffer.Unpooled;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.net.server.channel.handlers.EnhanceHandler.CubeKey;
import org.gms.net.server.channel.handlers.EnhanceHandler.EquipSnapshot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.gms.net.server.channel.handlers.CubeBilling.*;
import static org.junit.jupiter.api.Assertions.*;

class CubeBillingTest {
    private static final short SLOT = 150, CASH = 160, MATERIAL = 170;
    private static final CubeKey BLACK = new CubeKey((byte) 2, SLOT, CASH, 5062010, (short) 31234);
    private final Session session = new Session();
    private final Inventory equips = new Inventory(null, InventoryType.EQUIP, (short) 192);
    private final Inventory cash = new Inventory(null, InventoryType.CASH, (short) 192);
    private final Inventory etc = new Inventory(null, InventoryType.ETC, (short) 192);
    private final Equip equip = new Equip(1302248, SLOT);
    private final Item cube = new Item(BLACK.cashId(), CASH, (short) 1);
    private final Item essence = new Item(ESSENCE, MATERIAL, (short) 1);
    private int meso = 288000;
    private int rolls;
    private int charges;

    @BeforeEach
    void setup() {
        equip.setPotState(2);
        equip.setPotential1(20041);
        equips.addItemFromDB(equip);
        cash.addItemFromDB(cube);
        etc.addItemFromDB(essence);
    }

    @Test
    void chargesFollowLevelAndExactItemId() {
        for (int id : new int[]{5062009, 5062010, 5062500}) {
            assertEquals(new Price(0, true), price(id, 29));
            assertEquals(new Price(900, true), price(id, 30));
            assertEquals(new Price(4761, true), price(id, 69));
            assertEquals(new Price(24500, true), price(id, 70));
            assertEquals(new Price(70805, true), price(id, 119));
            assertEquals(new Price(288000, true), price(id, 120));
        }
        for (int id : new int[]{5062090, 5062501, 5062502, 5062503}) {
            assertEquals(new Price(800000, false), price(id, 200));
        }
        assertEquals(new Price(0, true), price(5062000, 200));
        assertEquals(new Price(0, false), price(5062002, 200));
        assertNull(price(5062999, 120));
        assertNull(price(5062010, -1));
        assertNull(price(5062010, Integer.MAX_VALUE));
    }

    @Test
    void priceResponseIncludesBothSlotsOriginalActionAndRequiredItem() {
        var price = session.offer(BLACK, equips, cash, 120);
        assertEquals(new Price(288000, true), price);
        var input = new ByteBufInPacket(Unpooled.wrappedBuffer(packet(BLACK, price).getBytes()));
        assertEquals(SendOpcode.ENHANCE_RESULT.getValue(), input.readShort());
        assertEquals(25, input.readByte());
        assertEquals(1, input.readByte());
        assertEquals(SLOT, input.readShort());
        assertEquals(19, input.available());
        assertEquals(BLACK.token(), input.readShort());
        assertEquals(BLACK.action(), input.readByte());
        assertEquals(CASH, input.readShort());
        assertEquals(BLACK.cashId(), input.readInt());
        assertEquals(288000, input.readInt());
        assertEquals(ESSENCE, input.readInt());
        assertEquals(1, input.readShort());
        assertEquals(0, input.available());
        assertEquals(25, packet(BLACK, null).getBytes().length);
        assertSame(cube, cash.getItem(CASH));
        assertSame(essence, etc.getItem(MATERIAL));
    }

    private boolean debit(int fee) {
        if (fee > meso) return false;
        meso -= fee;
        return true;
    }

    private byte commit(boolean roll) {
        return EnhanceHandler.withMaterial(equips, SLOT, equip, cash, CASH, BLACK.cashId(),
                original -> (byte) (session.pay(BLACK, equip, original, 120, etc, () -> roll, this::debit) == null ? 0 : 1),
                charge -> charges++);
    }

    @Test
    void locksAtQuoteOrPaymentPreventSpendingAndLockedEssenceIsSkipped() {
        short lock = org.gms.constants.inventory.ItemConstants.LOCK;
        equip.setFlag(lock);
        assertFalse(EnhanceHandler.canReroll(equip, BLACK.cashId()));
        assertNull(session.offer(BLACK, equips, cash, 120));
        equip.setFlag((short) 0);
        cube.setFlag(lock);
        assertNull(session.offer(BLACK, equips, cash, 120));
        cube.setFlag((short) 0);
        assertNotNull(session.offer(BLACK, equips, cash, 120));
        cube.setFlag(lock);
        assertEquals(0, commit(true));
        cube.setFlag((short) 0);
        equip.setFlag(lock);
        assertEquals(0, commit(true));
        equip.setFlag((short) 0);
        essence.setFlag(lock);
        assertEquals(0, commit(true));
        assertSame(cube, cash.getItem(CASH));
        assertEquals(288000, meso);
        etc.addItemFromDB(new Item(ESSENCE, (short) 171, (short) 1));
        assertEquals(1, commit(true));
        assertSame(essence, etc.getItem(MATERIAL));
        assertNull(etc.getItem((short) 171));
        assertEquals(0, meso);
    }

    @Test
    void insufficientFundsMissingEssenceOrInvalidRollDoNotConsumeAnyMaterial() {
        assertEquals(0, commit(true));
        assertNotNull(session.offer(BLACK, equips, cash, 120));
        assertEquals(0, commit(false));
        meso--;
        assertEquals(0, commit(true));
        assertSame(essence, etc.getItem(MATERIAL));
        meso++;
        essence.setExpiration(1);
        assertEquals(0, commit(true));
        etc.removeSlot(MATERIAL);
        assertEquals(0, commit(true));
        assertSame(cube, cash.getItem(CASH));
        assertEquals(288000, meso);
        assertEquals(0, charges);
    }

    @Test
    void sameIdReplacementSlotOrChangedTargetAndPriceInvalidateInvoice() {
        assertNotNull(session.offer(BLACK, equips, cash, 120));
        assertNull(session.pay(BLACK, equip, cube, 121, etc, () -> true, this::debit));
        equip.setPotential1(20042);
        assertEquals(0, commit(true));
        equip.setPotential1(20041);
        cash.removeSlot(CASH);
        cash.addItemFromDB(new Item(BLACK.cashId(), CASH, (short) 1));
        assertEquals(0, commit(true));
        assertEquals(288000, meso);
        assertSame(essence, etc.getItem(MATERIAL));
    }

    @Test
    void previewPaysOnceAndAppliesEvenAfterLastCubeAndEssenceHaveGone() {
        assertNotNull(session.offer(BLACK, equips, cash, 120));
        var preview = new EquipSnapshot();
        assertEquals(1, EnhanceHandler.cubeRequest(BLACK, (byte) 1, equips, cash, equip, preview,
                () -> assertNotNull(session.pay(BLACK, equip, cube, 120, etc, () -> {
                    rolls++;
                    preview.potential1 = 20042;
                    return true;
                }, this::debit)), () -> fail("preview wrote new lines"), charge -> charges++));
        assertEquals(20041, equip.getPotential1());
        assertNull(etc.getItem(MATERIAL));
        assertNull(cash.getItem(CASH));
        assertEquals(0, meso);
        var result = new EquipSnapshot();
        for (int expected : new int[]{1, 0}) {
            assertEquals(expected, EnhanceHandler.cubeRequest(BLACK, (byte) 2, equips, cash, equip, result,
                    () -> fail("second roll"), () -> equip.setPotential1(result.potential1),
                    charge -> fail("second charge")));
        }
        assertEquals(20042, equip.getPotential1());
        cash.addItemFromDB(cube);
        etc.addItemFromDB(essence);
        assertNull(session.offer(BLACK, equips, cash, 120));
        assertEquals(0, commit(true));
        assertEquals(1, rolls);
        assertEquals(1, charges);
    }
}
