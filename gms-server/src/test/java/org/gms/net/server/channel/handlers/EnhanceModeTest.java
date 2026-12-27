package org.gms.net.server.channel.handlers;

import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.net.server.channel.handlers.EnhanceHandler.EquipSnapshot;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.gms.net.server.channel.handlers.EnhanceHandler.*;
import static org.junit.jupiter.api.Assertions.*;

class EnhanceModeTest {
    private final Inventory equips = new Inventory(null, InventoryType.EQUIP, (short) 192);
    private final Inventory cash = new Inventory(null, InventoryType.CASH, (short) 24);
    private final Equip equip = new Equip(1302248, (short) 150);
    private final Item cube = new Item(5062010, (short) 7, (short) 2);

    @Test
    void onlyBlackAndWhiteHavePreviewAndStarForceIsExecutionOnly() {
        for (int i = Byte.MIN_VALUE; i <= Byte.MAX_VALUE; i++) {
            byte mode = (byte) i;
            for (byte disabled : new byte[]{3, 6, 7, 8, 9, 10, 11, 14, 15, 16, 17, 18, 19}) {
                assertFalse(modeAllowed(disabled, mode));
            }
            for (byte ordinary : new byte[]{12, 13, 20, 22}) {
                assertEquals(mode == 0, modeAllowed(ordinary, mode));
            }
            assertEquals(mode == 0, modeAllowed((byte) 21, mode));
            for (byte action = 1; action <= 9; action++) {
                boolean expected = switch (action) {
                    case 1, 4 -> mode == 0;
                    case 2, 5 -> mode == 1 || mode == 2;
                    default -> false;
                };
                assertEquals(expected, modeAllowed(action, mode));
            }
        }
    }

    @Test
    void eachCubeHasOneActionAndNeverDoublesAsASoul() {
        int[][] pairs = {{5062000, 1}, {5062002, 1}, {5062009, 1}, {5062010, 2}, {5062090, 2},
                {5062500, 4}, {5062501, 4}, {5062502, 4}, {5062503, 5}, {5062113, 0}, {10000, 0},
                {5062001, 0}, {5062103, 0}, {5062102, 0}, {5062005, 0}, {2048300, 0}};
        for (int[] pair : pairs) {
            for (byte action = 1; action <= 9; action++) {
                assertEquals(action == pair[1], cubeTier(action, pair[0]) != null);
            }
            assertEquals(pair[0] == 5062113, soulMaterial(pair[0]));
        }
        assertTrue(soulMaterial(2590000));
        assertTrue(soulMaterial(2590018));
        assertFalse(soulMaterial(2590019));
        assertTrue(soulMaterial(2591000));
        assertTrue(soulMaterial(2591999));
        assertFalse(soulMaterial(2592000));
    }

    @Test
    void cubesNeedTheirOwnRevealedLinesAndNeverDowngrade() {
        assertFalse(canReroll(equip, 5062009));
        equip.setPotState(20);
        equip.setPotential1(10001);
        assertFalse(canReroll(equip, 5062000));
        assertTrue(canReroll(equip, 5062009));
        assertFalse(canReroll(equip, 5062503));
        equip.setAddState(1);
        equip.setBonusPotential1(20001);
        assertTrue(canReroll(equip, 5062503));
        assertEquals(0, PotentialRollConfig.defaultPotentialFlag(5062503) & PotentialRollConfig.F_NO_UP);
    }

    private static CubeKey key(byte action, int id) {
        return new CubeKey(action, (short) 150, (short) 7, id, (short) 55);
    }

    private byte accept(CubeKey key, Inventory bag, Equip target) {
        var snapshot = new EquipSnapshot();
        return cubeRequest(key, (byte) 2, bag, cash, target, snapshot, () -> fail("unexpected roll"),
                () -> target.setPotential1(snapshot.potential1), cost -> fail("charged twice"));
    }

    private byte pay(CubeKey key) {
        var snapshot = new EquipSnapshot();
        return cubeRequest(key, (byte) 1, equips, cash, equip, snapshot, () -> snapshot.potential1 = 42,
                () -> fail("candidate changed the equipment"), cost -> {});
    }

    @Test
    void lastCubePaysOnceAndApplyingStillWorksAfterMaterialDisappears() {
        equips.addItemFromDB(equip);
        for (byte action : new byte[]{2, 5}) {
            int id = action == 2 ? 5062010 : 5062503;
            CubeKey key = key(action, id);
            equip.setPotential1(0);
            assertEquals(0, accept(key, equips, equip));
            assertEquals(0, pay(key));
            assertEquals(0, accept(key, equips, equip));
            cash.addItemFromDB(new Item(id, (short) 7, (short) 1));
            assertEquals(1, pay(key));
            assertNull(cash.getItem((short) 7));
            assertEquals(0, equip.getPotential1());
            assertEquals(1, accept(key, equips, equip));
            assertEquals(42, equip.getPotential1());
            assertEquals(0, accept(key, equips, equip));
        }
    }

    @Test
    void actionTicketInventoryAndOriginalMaterialCoordinatesMustMatch() {
        equips.addItemFromDB(equip);
        cash.addItemFromDB(cube);
        CubeKey original = key((byte) 2, cube.getItemId());
        assertEquals(1, pay(original));
        assertEquals(0, pay(original));
        assertEquals(1, cube.getQuantity());
        assertEquals(0, accept(key((byte) 5, 5062503), equips, equip));
        assertEquals(0, accept(key((byte) 2, 5062090), equips, equip));
        assertEquals(0, accept(new CubeKey((byte) 2, (short) 150, (short) 8, 5062010, (short) 55), equips, equip));
        assertEquals(0, accept(new CubeKey((byte) 2, (short) 150, (short) 7, 5062010, (short) 56), equips, equip));
        assertEquals(0, accept(new CubeKey((byte) 2, (short) 151, (short) 7, 5062010, (short) 55), equips, equip));
        Inventory foreign = new Inventory(null, InventoryType.EQUIP, (short) 192);
        foreign.addItemFromDB(equip);
        assertEquals(0, accept(original, foreign, equip));
        Item replacement = new Item(5062090, (short) 7, (short) 3);
        cash.addItemFromDB(replacement);
        assertEquals(1, accept(original, equips, equip));
        assertEquals(3, replacement.getQuantity());
    }

    @Test
    void equipmentIdentityAndOriginalStatsAreBoundToPayment() {
        equips.addItemFromDB(equip);
        cash.addItemFromDB(cube);
        CubeKey key = key((byte) 2, cube.getItemId());
        assertEquals(1, pay(key));
        Equip other = new Equip(1302248, (short) 150);
        equips.addItemFromDB(other);
        assertEquals(0, accept(key, equips, other));
        assertEquals(0, other.getPotential1());
        equips.addItemFromDB(equip);
        assertEquals(0, pay(key));
        key = new CubeKey((byte) 2, (short) 150, (short) 7, cube.getItemId(), (short) 56);
        assertEquals(1, pay(key));
        equip.setPotential1(13);
        assertEquals(0, accept(key, equips, equip));
        assertEquals(13, equip.getPotential1());
        equip.setPotential1(0);
        assertEquals(0, accept(key, equips, equip));
    }

    @Test
    void delayedDuplicateAfterApplyCannotChargeOrReplaceNewCandidate() {
        equips.addItemFromDB(equip);
        Item stack = new Item(5062010, (short) 7, (short) 4);
        cash.addItemFromDB(stack);
        CubeKey first = key((byte) 2, stack.getItemId());
        CubeKey next = new CubeKey((byte) 2, (short) 150, (short) 7, stack.getItemId(), (short) 56);
        assertEquals(1, pay(first));
        assertEquals(1, accept(first, equips, equip));
        assertEquals(0, pay(first));
        assertEquals(1, pay(next));
        assertEquals(0, pay(first));
        assertEquals(1, accept(next, equips, equip));
        assertEquals(2, stack.getQuantity());
    }

    @Test
    void ordinaryCubeChargesAndWritesImmediately() {
        equips.addItemFromDB(equip);
        cash.addItemFromDB(new Item(5062000, (short) 7, (short) 1));
        var snapshot = new EquipSnapshot();
        assertEquals(1, cubeRequest(key((byte) 1, 5062000), (byte) 0, equips, cash, equip, snapshot,
                () -> snapshot.potential1 = 7, () -> equip.setPotential1(snapshot.potential1), cost -> {}));
        assertEquals(7, equip.getPotential1());
        assertNull(cash.getItem((short) 7));
    }

    @Test
    void flameUsesTheRequestedTabAndTheExactStack() {
        equips.addItemFromDB(equip);
        Inventory use = new Inventory(null, InventoryType.USE, (short) 192);
        Item first = new Item(2048753, (short) 1, (short) 1);
        Item selected = new Item(2048753, (short) 166, (short) 1);
        use.addItemFromDB(first);
        use.addItemFromDB(selected);
        assertEquals(0, withMaterial(equips, (short) 150, equip, cash, (short) 1, 2048753,
                item -> fail(), cost -> fail()));
        assertEquals(1, withMaterial(equips, (short) 150, equip, use, (short) 166, 2048753,
                item -> (byte) 1, cost -> {}));
        assertSame(first, use.getItem((short) 1));
        assertNull(use.getItem((short) 166));
    }

    @Test
    void failureAndStaleSlotNeverSpendAndExecutionChargesSelectedStackOnly() {
        Item other = new Item(cube.getItemId(), (short) 1, (short) 2);
        equips.addItemFromDB(equip);
        cash.addItemFromDB(other);
        cash.addItemFromDB(cube);
        var sends = new AtomicInteger();
        assertEquals(0, withMaterial(equips, (short) 150, equip, cash, (short) 7, cube.getItemId(),
                item -> (byte) 0, cost -> fail()));
        assertEquals(0, withMaterial(equips, (short) 150, equip, cash, (short) 6, cube.getItemId(),
                item -> fail(), cost -> fail()));
        assertEquals(0, withMaterial(equips, (short) 150, equip, cash, (short) 7, 5062503,
                item -> fail(), cost -> fail()));
        assertEquals(2, cube.getQuantity());
        assertEquals(1, withMaterial(equips, (short) 150, equip, cash, (short) 7, cube.getItemId(),
                item -> (byte) 1, cost -> sends.incrementAndGet()));
        assertEquals(1, cube.getQuantity());
        assertEquals(2, other.getQuantity());
        assertEquals(1, sends.get());
        equips.removeSlot((short) 150);
        assertEquals(0, withMaterial(equips, (short) 150, equip, cash, (short) 7, cube.getItemId(),
                item -> fail(), cost -> fail()));
        assertEquals(1, cube.getQuantity());
    }
}
