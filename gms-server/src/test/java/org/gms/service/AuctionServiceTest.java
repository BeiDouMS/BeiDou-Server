package org.gms.service;

import org.gms.client.inventory.Equip;
import org.gms.client.inventory.FlameTrade;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.manipulator.KarmaManipulator;
import org.gms.service.AuctionService.AuctionItem;
import org.junit.jupiter.api.Test;

import static org.gms.service.AuctionService.*;
import static org.junit.jupiter.api.Assertions.*;

class AuctionServiceTest {
    private static AuctionItem listing() {
        AuctionItem row = new AuctionItem();
        row.setAccountId(77);
        row.setInventoryType(4);
        row.setItemId(4000000);
        row.setQuantity(8);
        row.setExpiredDate(1000);
        row.setMeso(1024);
        return row;
    }

    @Test
    void quotesAreExactAndExpireAtTheBoundary() {
        AuctionItem row = listing();
        assertEquals(8192, charge(row, 8, 8192, true, 999, 1));
        assertEquals(3072, charge(row, 3, 1024, false, 999, 1));
        assertEquals(-1, charge(row, 8, 8192, true, 1000, 1));
        assertEquals(-1, charge(row, 8, 8192, true, 999, 77));
        assertEquals(-1, charge(row, 8, 1024, true, 999, 1));
        assertEquals(-1, charge(row, 8, 8192, false, 999, 1));
        assertEquals(-1, charge(row, 9, 1024, false, 999, 1));
        assertEquals(-1, charge(row, 0, 1024, false, 999, 1));
        row.setExpiration(900);
        assertEquals(-1, charge(row, 2, 1024, false, 900, 1));
        row.setExpiration(-1);
        row.setInventoryType(1);
        assertEquals(-1, charge(row, 1, 1024, false, 900, 1));
        row.setQuantity(1);
        row.setMeso(Long.MAX_VALUE);
        assertEquals(-1, charge(row, 1, Long.MAX_VALUE, true, 900, 1));
        assertTrue(priceAllowed(MAX_PRICE, Short.MAX_VALUE));
        assertFalse(priceAllowed(MAX_PRICE + 1, 1));
        assertFalse(priceAllowed(999, 1));
        assertFalse(priceAllowed(1000, 32768));
    }

    @Test
    void onlyTheFinalSaleOrReturnRecoversTheDeposit() {
        assertEquals(2000, shelfFee(null));
        assertEquals(0, shelfFee(0L));
        assertEquals(3500, shelfFee(3500L));
        assertEquals(972, proceeds(1024, 0));
        assertEquals(2972, proceeds(1024, 2000));
        assertEquals(950_000_000_000L - 1, proceeds(MAX_PRICE, 0));
        assertEquals(-1, proceeds(-1, 2000));
        assertThrows(ArithmeticException.class, () -> proceeds(1000, Long.MAX_VALUE));
    }

    @Test
    void sellerAndBuyerCanEachClaimExactlyOnceInEitherOrder() {
        for (boolean sellerFirst : new boolean[]{true, false}) {
            AuctionItem row = listing();
            row.setBuyer(30);
            row.setBuyerAccId(55);
            row.setBid(8192);
            row.setStatus(STATUS_SOLD);
            assertEquals(-1, claimed(row, 999, 31));
            assertEquals(-1, claimed(row, 77, 31));
            assertEquals(-1, claimed(row, 55, 30));
            int first = sellerFirst ? 77 : 55, other = sellerFirst ? 55 : 77;
            int mode = sellerFirst ? 30 : 31;
            int state = claimed(row, first, mode);
            assertEquals(sellerFirst ? 18 : 17, state);
            row.setStatus(state);
            assertEquals(-1, claimed(row, first, mode));
            row.setStatus(claimed(row, other, 61 - mode));
            assertEquals(sellerFirst ? 27 : 28, row.getStatus());
            assertEquals(0, actionFor(row, 77));
            assertEquals(0, actionFor(row, 55));
        }
        AuctionItem unsold = listing();
        unsold.setStatus(STATUS_TAKEN_DOWN);
        assertEquals(-1, claimed(unsold, 55, 31));
        assertEquals(-1, claimed(unsold, 77, 30));
        unsold.setStatus(claimed(unsold, 77, 31));
        assertEquals(STATUS_RELIST_HISTORY, unsold.getStatus());
        assertEquals(-1, claimed(unsold, 77, 31));
    }

    @Test
    void equipmentPreservesHighOptionsFlameSoulAnvilLimitBreakAndScissors() {
        Equip source = new Equip(1302248, (short) 2);
        source.setSN(78);
        source.setPotential1(40501);
        source.setBonusPotential3(60800);
        source.setPotState(4);
        source.setAddState(20);
        source.setPotOptionLevel(16);
        source.setAddOptionLevel(17);
        source.setSoul(32000);
        source.setSoulOption(456789);
        source.setSoulEnchanter(2049401);
        source.setSoulSkill(80001234);
        source.setSfBonusStreak(1);
        source.setStarForce(12);
        source.setAnvilItemId(1302001);
        source.setLimitBreak(9_000_000_000L);
        source.setAddLimitPoint(8_000_000_000L);
        source.setAddLimitNum(1);
        source.setSpark(5);
        source.getNirvanaFlame().setNwatk((short) 88);
        source.getNirvanaFlame().setNmatk((short) 77);
        source.getNirvanaFlame().setNallStat((short) 3);
        source.setArcExp(44000);
        source.setAutExp(50000);
        FlameTrade.onFlame(source, false);
        assertTrue(FlameTrade.bindOnEquip(source));
        assertTrue(FlameTrade.cut(source));
        var row = listing();
        row.setInventoryType(1);
        row.setItemId(source.getItemId());
        row.setQuantity(1);
        row.setFlag(source.getFlag());
        assertNull(restoreItem(row));
        row.setEquipSnapshot(captureEquip(source));
        Equip restored = assertInstanceOf(Equip.class, restoreItem(row));
        String packed = AuctionMetadata.encode(source, 2000);
        assertTrue(packed.length() <= 255);
        assertEquals(2000, AuctionMetadata.restore(packed, restored));
        assertEquals(78, restored.getSN());
        assertEquals(40501, restored.getPotential1());
        assertEquals(60800, restored.getBonusPotential3());
        assertEquals(4, restored.getPotState());
        assertEquals(20, restored.getAddState());
        assertEquals(16, restored.getPotOptionLevel());
        assertEquals(17, restored.getAddOptionLevel());
        assertEquals(32000, restored.getSoul());
        assertEquals(456789, restored.getSoulOption());
        assertEquals(2049401, restored.getSoulEnchanter());
        assertEquals(80001234, restored.getSoulSkill());
        assertEquals(1, restored.getSfBonusStreak());
        assertEquals(12, restored.getStarForce());
        assertEquals(1302001, restored.getAnvilItemId());
        assertEquals(9_000_000_000L, restored.getLimitBreak());
        assertEquals(8_000_000_000L, restored.getAddLimitPoint());
        assertEquals(1, restored.getAddLimitNum());
        assertEquals(5, restored.getSpark());
        assertEquals(88, restored.getNirvanaFlame().getNwatk());
        assertEquals(77, restored.getNirvanaFlame().getNmatk());
        assertEquals(3, restored.getNirvanaFlame().getNallStat());
        assertEquals(44000, restored.getArcExp());
        assertEquals(50000, restored.getAutExp());
        assertEquals(9, FlameTrade.remaining(restored));
        assertTrue(KarmaManipulator.hasKarmaFlag(restored));
        KarmaManipulator.toggleKarmaFlagToUntradeable(restored);
        assertEquals(9, FlameTrade.remaining(restored));
        assertFalse(FlameTrade.transferable(restored));
        assertFalse(KarmaManipulator.hasKarmaFlag(restored));
    }

    @Test
    void metadataRejectsCorruptionAndCrossTypeRestoration() {
        var item = new Item(4000000, (short) 1, (short) 1);
        item.setSN(90);
        String data = AuctionMetadata.encode(item, 2000);
        item.setSN(42);
        assertEquals(0, AuctionMetadata.restore("", item));
        assertEquals(-1, AuctionMetadata.restore(data.substring(0, 5) + "B" + data.substring(6), item));
        assertEquals(-1, AuctionMetadata.restore(data, new Equip(1302248, (short) 1)));
        assertEquals(-1, AuctionMetadata.restore("XYA1:#", item));
        assertEquals(-1, AuctionMetadata.restore("XYA2:unrecognized", item));
        assertEquals(42, item.getSN());
        assertEquals(2000, AuctionMetadata.restore(data, item));
        assertEquals(90, item.getSN());
    }
}
