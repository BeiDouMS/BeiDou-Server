package org.gms.net.server.channel.handlers;

import org.gms.client.inventory.Equip;
import org.gms.server.ItemOptionData;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class StampUseTest {
    private static final List<Integer> MIXED = List.of(20041, 20042, 10042, 22041, 12042, 1, 99, 42041);

    // 不走 Equip 构造器的资源读取路径，保留真实字段及 setter 的 short 转换。
    private static Equip target() {
        Equip e = mock(Equip.class, CALLS_REAL_METHODS);
        doReturn(1302248).when(e).getItemId();
        doReturn((short) 1).when(e).getQuantity();
        e.setPotState(2);
        e.setPotential1(20041);
        e.setAddState(18);
        e.setBonusPotential1(22041);
        return e;
    }

    private static Random rolls(int... values) {
        return new Random(0) {
            int index;

            @Override
            public int nextInt(int bound) {
                assertTrue(index < values.length, "unexpected random draw");
                int value = values[index++];
                assertTrue(value >= 0 && value < bound);
                return value;
            }
        };
    }

    @Test
    void mainOnlyFillsOneLinePerUseAndPreservesBothGrades() {
        Equip e = target();
        assertEquals(1, StampUse.apply(e, 2049500, 80, 120, MIXED, rolls(79, 2, 1)));
        assertEquals(20041, e.getPotential1());
        assertEquals(20042, e.getPotential2());
        assertEquals(0, e.getPotential3());
        assertEquals(12, e.getPotOptionLevel());
        assertEquals(1, StampUse.apply(e, 2049501, 50, 120, MIXED, rolls(49, 1, 0)));
        assertEquals(10042, e.getPotential3());
        assertEquals(20042, e.getPotential2());
        assertEquals(2, e.getPotState());
        assertEquals(22041, e.getBonusPotential1());
        assertEquals(0, e.getBonusPotential2());
        assertEquals(0, e.getAddOptionLevel());
        assertEquals(18, e.getAddState());
        assertEquals(0, StampUse.apply(e, 2049500, 80, 120, MIXED, rolls()));
    }

    @Test
    void additionalUsesItsOwnPoolAndDoesNotNormalizeLegacyStateOnWrite() {
        Equip e = target();
        assertEquals(1, StampUse.apply(e, 2048300, 60, 121, MIXED, rolls(59, 3, 0)));
        assertEquals(12042, e.getBonusPotential2());
        assertEquals(0, e.getBonusPotential3());
        assertEquals(1, StampUse.apply(e, 2048301, 80, 121, MIXED, rolls(79, 0, 0)));
        assertEquals(22041, e.getBonusPotential3());
        assertEquals(22041, e.getBonusPotential1());
        assertEquals(12042, e.getBonusPotential2());
        assertEquals(18, e.getAddState());
        assertEquals(13, e.getAddOptionLevel());
        assertEquals(0, e.getPotential2());
        assertEquals(0, e.getPotOptionLevel());
        assertEquals(0, StampUse.apply(e, 2048301, 80, 121, MIXED, rolls()));
    }

    @Test
    void exactProbabilityBoundaryPaysForFailureAndChangesNothing() {
        Equip e = target();
        for (int[] stamp : new int[][]{{2049500, 80}, {2049501, 50}, {2048300, 60}, {2048301, 80}}) {
            assertEquals(2, StampUse.apply(e, stamp[0], stamp[1], 120, MIXED, rolls(stamp[1])));
        }
        assertEquals(20041, e.getPotential1());
        assertEquals(22041, e.getBonusPotential1());
        assertEquals(0, e.getPotential2());
        assertEquals(0, e.getBonusPotential2());
        assertEquals(0, e.getPotOptionLevel());
        assertEquals(0, e.getAddOptionLevel());
    }

    @Test
    void unopenedHolesWrongGroupAndInconsistentRanksAreRejectedBeforeRolling() {
        Equip e = target();
        for (int id : new int[]{0, 22041, 10042, 1, 20045, -1}) {
            e.setPotential1(id);
            assertEquals(0, StampUse.apply(e, 2049501, 50, 120, MIXED, rolls()));
        }
        e.setPotential1(20041);
        e.setPotential3(20042);
        assertEquals(0, StampUse.apply(e, 2049501, 50, 120, MIXED, rolls()));
        e.setPotential3(0);
        e.setPotential2(12042);
        assertEquals(0, StampUse.apply(e, 2049501, 50, 120, MIXED, rolls()));
        e.setPotential2(0);
        for (int state : new int[]{0, -1, 3, 4, 5, 16, 19, 21}) {
            e.setPotState(state);
            assertEquals(0, StampUse.apply(e, 2049501, 50, 120, MIXED, rolls()));
        }
        e.setAddState(20);
        e.setBonusPotential1(65535);
        assertEquals(0, StampUse.apply(e, 2048301, 80, 120, MIXED, rolls()));
    }

    @Test
    void legendaryOptionsSurviveBothMainAndAdditionalSlots() {
        Equip e = target();
        e.setPotState(4);
        e.setPotential1(40041);
        e.setAddState(20);
        e.setBonusPotential1(42041);
        var pool = List.of(40041, 40042, 42041, 42042, 30041, 32041, 30700, 40700, 65536);
        assertEquals(1, StampUse.apply(e, 2049500, 80, 120, pool, rolls(0, 2, 1)));
        assertEquals(1, StampUse.apply(e, 2048301, 80, 120, pool, rolls(0, 2, 1)));
        assertEquals(40041, e.getPotential1());
        assertEquals(40042, e.getPotential2());
        assertEquals(42041, e.getBonusPotential1());
        assertEquals(42042, e.getBonusPotential2());
        assertEquals(1, StampUse.apply(e, 2049501, 50, 120, pool, rolls(0, 1, 0)));
        assertEquals(1, StampUse.apply(e, 2048300, 60, 120, pool, rolls(0, 1, 0)));
        assertEquals(30041, e.getPotential3());
        assertEquals(32041, e.getBonusPotential3());
    }

    @Test
    void groupBoundsAndExcludedOptionsMatchHighVersion() {
        assertTrue(StampUse.current(41999, 4, true));
        assertTrue(StampUse.current(42999, 4, false));
        assertFalse(StampUse.current(42041, 4, true));
        assertFalse(StampUse.current(42040, 4, false));
        assertFalse(StampUse.current(40799, 4, true));
        assertFalse(StampUse.current(30700, 3, true));
        assertFalse(StampUse.lower(30799, 4, true));
        assertFalse(StampUse.current(40041 + 65536, 4, true));
        assertFalse(StampUse.current(-1, 4, true));
        assertFalse(StampUse.lower(40041, 5, true));
        assertFalse(StampUse.lower(10001, 0, true));
        assertTrue(StampUse.lower(12020, 1, false));
        assertFalse(StampUse.lower(12021, 1, false));
    }

    @Test
    void missingDataSpoofedRatesAndChangingTheExistingOptionLevelAreRejected() {
        Equip e = target();
        assertEquals(0, StampUse.apply(e, 2049501, 50, 120, List.of(), rolls()));
        assertEquals(0, StampUse.apply(e, 2049501, 50, 120, null, rolls()));
        assertEquals(0, StampUse.apply(e, 2049501, 50, -1, MIXED, rolls()));
        assertEquals(0, StampUse.apply(e, 2049501, 100, 120, MIXED, rolls()));
        assertEquals(0, StampUse.apply(e, 5062009, 80, 120, MIXED, rolls()));
        assertEquals(0, StampUse.apply(e, 2049599, 0, 120, MIXED, rolls()));
        e.setPotOptionLevel(10);
        assertEquals(0, StampUse.apply(e, 2049501, 50, 120, MIXED, rolls()));
        assertEquals(10, e.getPotOptionLevel());
    }

    @Test
    void dataPoolNeedsActualLevelCorrectPartAndCompatibleGroup() {
        Equip e = target();
        ItemOptionData data = mock(ItemOptionData.class);
        ItemOptionData.OptionLevel row = mock(ItemOptionData.OptionLevel.class);
        when(row.getLevel()).thenReturn(1);
        when(row.get(ItemOptionData.OptionType.incSTRr)).thenReturn(6);
        when(data.getAllIds()).thenReturn(List.of(20041, 20042, 20043, 20044, 22041, 10042, 1, 42041));
        for (int id : data.getAllIds()) {
            when(data.getOptionType(id)).thenReturn(10);
            when(data.getOption(id)).thenReturn(List.of(row));
        }
        when(data.getOptionType(20042)).thenReturn(51);
        when(data.getReqLevel(20043)).thenReturn(11);
        when(data.getOption(20044)).thenReturn(List.of());
        assertEquals(List.of(20041, 10042), StampUse.eligiblePool(e, 10, true, data));
        assertEquals(List.of(22041), StampUse.eligiblePool(e, 10, false, data));
        assertEquals(List.of(), StampUse.eligiblePool(e, 11, true, data));
        when(row.getLevel()).thenReturn(0);
        when(row.get(ItemOptionData.OptionType.incSTRr)).thenReturn(6);
        assertTrue(StampUse.eligiblePool(e, 10, true, data).isEmpty());
    }

    @Test
    void candidateRankDoesNotMutateEquipmentAndMissingTypeRequiresTextAndLevel() {
        Equip e = target();
        ItemOptionData data = mock(ItemOptionData.class);
        ItemOptionData.OptionLevel row = mock(ItemOptionData.OptionLevel.class);
        when(row.getLevel()).thenReturn(1);
        when(row.get(ItemOptionData.OptionType.incSTRr)).thenReturn(6);
        when(data.getAllIds()).thenReturn(List.of(40041, 40042, 40043, 40044, 40045, 42041, 20041));
        for (int id : data.getAllIds()) {
            when(data.getOptionType(id)).thenReturn(-1);
            when(data.getOption(id)).thenReturn(List.of(row));
        }
        when(data.getString(40041)).thenReturn("力量 +#incSTR");
        when(data.getString(40042)).thenReturn("  ");
        when(data.getString(40043)).thenReturn("力量 +#incSTR");
        when(data.getOption(40043)).thenReturn(List.of());
        when(data.getString(40044)).thenReturn("手套限定");
        when(data.getOptionType(40044)).thenReturn(54);
        when(data.getString(42041)).thenReturn("攻击力 +#incPAD");
        when(data.getString(20041)).thenReturn("力量 +#incSTR");
        assertEquals(List.of(40041), StampUse.eligiblePool(e, 10, true, 4, data));
        assertEquals(List.of(42041), StampUse.eligiblePool(e, 10, false, 4, data));
        assertEquals(List.of(20041), StampUse.eligiblePool(e, 10, true, data));
        assertTrue(StampUse.eligiblePool(e, 10, true, 5, data).isEmpty());
        assertEquals(2, e.getPotState());
        assertEquals(18, e.getAddState());
    }

    @Test
    void weaponShieldEmblemAndArmorSubtypesUseDistinctFilters() {
        for (int id : new int[]{1302248, 1342001, 1352000, 1092000, 1190001}) {
            assertTrue(StampUse.fits(10, id));
            assertFalse(StampUse.fits(20, id));
        }
        assertFalse(StampUse.fits(10, 1182000));
        assertTrue(StampUse.fits(20, 1182000));
        assertTrue(StampUse.fits(40, 1122000));
        assertTrue(StampUse.fits(54, 1082000));
        assertFalse(StampUse.fits(55, 1082000));
        assertFalse(StampUse.fits(90, 1302248));
        assertFalse(StampUse.fits(-1, 1302248));
    }
}
