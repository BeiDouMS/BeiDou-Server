package org.gms.server;

import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import static org.junit.jupiter.api.Assertions.*;

class SoulRulesTest {
    @Test void scrollBoundariesAndRestriction() {
        assertFalse(SoulRules.acceptsScroll(2590004,1302248,74));
        assertTrue(SoulRules.acceptsScroll(2590004,1302248,75));
        assertFalse(SoulRules.acceptsScroll(2590004,1000000,200));
        assertTrue(SoulRules.acceptsScroll(2590016,1302304,100));
        assertFalse(SoulRules.acceptsScroll(2590017,1302304,100));
        assertTrue(SoulRules.acceptsScroll(2590017,1302336,100));
        assertNull(SoulRules.marble(5062113));
        assertNull(SoulRules.marble(5062101));
        assertNull(SoulRules.marble(2591999));
    }
    @Test void limitedScrollUsesInclusiveWeaponBandAndZeroRemainingSlots() {
        for (int id : new int[]{2590000,2590001,2590002,2590003,2590011,2590012}) {
            int min = id <= 2590002 ? 120 : 100;
            int max = id <= 2590002 ? 135 : id == 2590003 ? 140 : 150;
            assertTrue(SoulRules.acceptsScroll(id, 1302248, min, 0));
            assertTrue(SoulRules.acceptsScroll(id, 1302248, max, 0));
            assertFalse(SoulRules.acceptsScroll(id, 1302248, min - 1, 0));
            assertFalse(SoulRules.acceptsScroll(id, 1302248, max + 1, 0));
            assertFalse(SoulRules.acceptsScroll(id, 1302248, min, 1));
        }
        assertTrue(SoulRules.acceptsScroll(2590008, 1302248, 75, 4));
    }
    @Test void statsAreBoundToActualBandAndType() {
        var zak = SoulRules.marble(2591155);
        assertEquals(163,zak.option());
        assertEquals(80001274,zak.skill());
        assertEquals("str",SoulRules.option(zak.option(),150).key());
        assertEquals(12,SoulRules.option(zak.option(),150).value());
        assertEquals(2,SoulRules.option(2011,100).value());
        assertEquals(3,SoulRules.option(2011,150).value());
        assertEquals(15,SoulRules.option(70057,250).value());
        assertEquals("all",SoulRules.option(70057,250).key());
        assertEquals(0,SoulRules.marble(2591391).option());
    }
    @Test void allPoolsHaveNineDistinctAvailableTemplates() {
        var shards = new HashSet<Integer>();
        for (var pool : SoulCollection.pools()) {
            assertTrue(shards.add(pool.fragment()));
            var rewards = new HashSet<Integer>();
            for (int i=0;i<9;++i) {
                int id = pool.roll(i);
                assertTrue(rewards.add(id));
                assertNotNull(SoulRules.marble(id), Integer.toString(id));
                assertTrue(SoulRules.marble(id).skill()>0);
            }
        }
        assertEquals(19,shards.size());
        assertFalse(SoulCollection.supports(2435719));
    }
    @Test void collectionCannotOverwriteAnotherSaveOrOverspend() {
        var data = new HashMap<Short,String>();
        int[] counts = SoulCollection.decode(null);
        counts[0]=10;
        data.put(SoulCollection.AREA,SoulCollection.encode(counts));
        assertArrayEquals(counts,SoulCollection.decode(data.get(SoulCollection.AREA)));
        assertNull(SoulCollection.decode("other"));
        assertNull(SoulCollection.decode("s282v1:100000"));
        var pool = SoulCollection.pools().get(0);
        var bag = new Inventory(null, InventoryType.USE, (short)1);
        bag.addItemAt((short)1,new Item(2000000,(short)1,(short)1));
        assertNull(SoulCollection.exchange(bag,data,pool.fragment(),10,pool.first(),false));
        assertArrayEquals(counts,SoulCollection.decode(data.get(SoulCollection.AREA)));
        bag.removeSlot((short)1);
        assertNull(SoulCollection.exchange(bag,data,pool.fragment(),10,2591155,false));
        assertNull(SoulCollection.exchange(bag,data,pool.fragment(),11,pool.first(),false));
        assertNotNull(SoulCollection.exchange(bag,data,pool.fragment(),10,pool.first(),false));
        assertEquals(0,SoulCollection.decode(data.get(SoulCollection.AREA))[0]);
        bag.removeSlot((short)1);
        assertNull(SoulCollection.exchange(bag,data,pool.fragment(),10,pool.first(),false));
    }
    @Test void supplementDoesNotReplaceConfiguredDropsOrPayDecoys() {
        var empty = java.util.List.<org.gms.server.life.MonsterDropEntry>of();
        var supplementary = SoulBossDrops.preview(8800002, empty);
        assertEquals(3, supplementary.size());
        assertTrue(supplementary.stream().anyMatch(row -> row.itemId == 2431710));
        assertSame(supplementary, SoulBossDrops.preview(8800002, supplementary));
        assertSame(empty, SoulBossDrops.preview(8900103, empty));
        assertSame(empty, SoulBossDrops.preview(8920106, empty));
        assertSame(empty, SoulBossDrops.preview(8800000, empty));
        assertSame(empty, SoulBossDrops.preview(2220000, empty));
    }

    @Test void eachFinalBossResetsAtFour() {
        var before = java.time.Instant.parse("2026-12-25T19:59:59Z");
        String first = SoulBossDrops.claim(null, 1, before);
        assertNotNull(first);
        assertNull(SoulBossDrops.claim(first, 1, before));
        String second = SoulBossDrops.claim(first, 4, before);
        assertNotNull(second);
        assertNull(SoulBossDrops.claim(second, 1, before));
        assertNotNull(SoulBossDrops.claim(second, 1, before.plusSeconds(1)));
        assertNull(SoulBossDrops.claim("occupied", 4, before));
    }
    @Test void openingAndReplacingNeverTreatTheShortAsASkill() {
        var item = new org.gms.client.inventory.Equip(1302248, (short)1);
        var rng = new java.util.Random(813);
        assertFalse(SoulRules.attach(item, 2591155, rng));
        assertEquals(0, SoulRules.wire(item));
        assertEquals(0, SoulWeaponService.applyScroll(item, 2590004));
        assertEquals(1001, SoulRules.wire(item));
        assertTrue(SoulRules.attach(item, 2591155, rng));
        assertEquals(156, SoulRules.wire(item));
        assertEquals(163, item.getSoulOption());
        assertEquals(80001274, item.getSoulSkill());
        assertFalse(SoulRules.attach(item, 5062113, rng));
        assertEquals(156, SoulRules.wire(item));
        item.setSoul(2591155);
        assertEquals(156, SoulRules.wire(item));
        assertTrue(SoulRules.attach(item, 2591391, rng));
        assertEquals(392, SoulRules.wire(item));
        assertTrue(item.getSoulOption() >= 32001 && item.getSoulOption() <= 32052);
        assertNotNull(SoulRules.option(item.getSoulOption(),100));
    }
}
