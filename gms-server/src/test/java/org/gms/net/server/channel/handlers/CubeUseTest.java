package org.gms.net.server.channel.handlers;

import org.gms.client.inventory.Equip;
import org.gms.server.ItemInformationProvider;
import org.gms.server.ItemOptionData;
import org.gms.server.OptionBonuses;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class CubeUseTest {
    private static final Random NO_UP = new Random(17) {
        @Override public int nextInt(int bound) { return bound - 1; }
    };

    @Test
    void actualTemplatesAndChances() {
        var ii = ItemInformationProvider.getInstance();
        for (int id : new int[]{2048716, 2048717, 2048748, 2048751, 2048753, 2048755, 2049500, 2049501, 2048300, 2048301, 5062000, 5062002, 5062009, 5062010, 5062090, 5062500, 5062501, 5062502, 5062503, 5064501, 5064502, 5570000}) {
            var item = ii.getEquipStats(id);
            assertNotNull(item, "Item " + id);
            if (id >= 5000000) assertEquals(1, item.get("cash"), "cash " + id);
            else if (id / 100 == 20487) assertEquals(250, item.get("reqEquipLevelMax"));
            else assertEquals(HighVersionEnhanceItems.stampSuccessPercent(id), item.get("success"));
        }
        assertEquals(710, CubeUse.per100k(5062002, 1));
        assertEquals(97, CubeUse.per100k(5062502, 3));
        assertEquals(0, CubeUse.per100k(5062000, 3));
        assertEquals(0, CubeUse.per100k(5062503, 4));
    }

    @Test
    void realMainAndBonusRollsCanBeStampedAtEveryRank() {
        Equip e = new Equip(1302248, (short) 1);
        int level = CubeUse.req(e);
        assertEquals(135, level);
        for (int rank = 1; rank <= 4; rank++) {
            for (boolean main : new boolean[]{true, false}) {
                e.setPotState(rank);
                e.setAddState(rank + 16);
                e.setPotential1(rank * 10000 + 41);
                e.setBonusPotential1(rank * 10000 + 2041);
                e.setPotential2(0);
                e.setBonusPotential2(0);
                e.setPotential3(0);
                e.setBonusPotential3(0);
                var roll = CubeUse.roll(e, main ? 5062010 : 5062503, NO_UP);
                assertNotNull(roll, "rank " + rank + " main " + main);
                assertEquals(rank, roll.rank());
                assertTrue(StampUse.current(roll.first(), rank, main));
                assertTrue(roll.second() > 0);
                assertEquals(0, roll.third());
                if (main) {
                    e.setPotential1(roll.first());
                    e.setPotential2(roll.second());
                } else {
                    e.setBonusPotential1(roll.first());
                    e.setBonusPotential2(roll.second());
                }
                var pool = StampUse.eligiblePool(e, level, main);
                assertEquals(1, StampUse.apply(e, main ? 2049500 : 2048301, 80, level, pool, new Random(0)));
                assertTrue((main ? e.getPotential3() : e.getBonusPotential3()) > 0);
            }
        }
    }

    @Test
    void realSsLinesSurviveCopyAndUseSameIntegerMathAsClient() {
        Equip e = new Equip(1302248, (short) 1);
        e.setPotential1(40041);
        e.setBonusPotential1(42041);
        Equip copy = (Equip) e.copy();
        assertEquals(40041, copy.getPotential1());
        assertEquals(42041, copy.getBonusPotential1());
        var stats = new OptionBonuses();
        stats.add(copy);
        assertEquals(19, stats.rate[0]);
        assertEquals(23, stats.extra(0, 101, 4));
        assertEquals(4, stats.extra(1, 101, 4));
        assertEquals(0, stats.extra(4, 101, 4));
        assertEquals(256, ItemOptionData.getInstance().getAllIds().stream().filter(id -> id >= 10000 && id < 43000)
                .filter(id -> OptionBonuses.active(ItemOptionData.getInstance().getOption(id).get(5))).count());
    }
}
