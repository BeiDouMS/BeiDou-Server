package org.gms.service;

import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.client.Skill;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.VCoreSkillEntry;
import org.gms.constants.inventory.ItemConstants;
import org.gms.model.pojo.SkillEntry;
import org.gms.util.Pair;
import org.gms.dao.VCoreDAO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import static org.gms.service.VCoreService.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class VCoreMatrixTest {
    private static final int CID = -930810;
    private static final int HERO = 400011001;
    private static final int OLD = 10011001;
    private static final VCoreCatalog.Core CORE = new VCoreCatalog.Core(10010001, HERO, 1, 30);

    private MockedStatic<VCoreDAO> dao;
    private boolean canSave;
    private VCoreSkillEntry first, second, locked;

    private static VCoreSkillEntry old(int lock) {
        return new VCoreSkillEntry(OLD, 1, 0, HERO, 0, 0, -1L, 1, -1, lock);
    }

    @BeforeEach
    void setUp() {
        VCoreService.clear(CID);
        canSave = true;
        first = old(0);
        second = old(0);
        locked = old(1);
        dao = mockStatic(VCoreDAO.class);
        dao.when(() -> VCoreDAO.loadAll(eq(CID), anyInt(), any(), any(), any(), any())).thenAnswer(invocation -> {
            Consumer<List<VCoreSkillEntry>> rows = invocation.getArgument(2);
            IntConsumer fragments = invocation.getArgument(3);
            Consumer<int[]> slots = invocation.getArgument(4);
            IntConsumer points = invocation.getArgument(5);
            rows.accept(List.of(first, second, locked));
            fragments.accept(140);
            slots.accept(new int[SLOT_MAX]);
            points.accept(20);
            return true;
        });
        dao.when(() -> VCoreDAO.saveAll(eq(CID), anyList(), anyInt(), any(int[].class)))
                .thenAnswer(invocation -> canSave);
        dao.when(() -> VCoreDAO.saveAll(eq(CID), anyList(), anyInt(), any(int[].class), anyInt(), isNull()))
                .thenAnswer(invocation -> canSave);
        assertTrue(loadOnce(CID));
    }

    @AfterEach
    void tearDown() {
        VCoreService.clear(CID);
        dao.close();
    }

    private Character learner(Job job, int skillId) {
        Character chr = mock(Character.class);
        when(chr.getId()).thenReturn(CID);
        when(chr.getJob()).thenReturn(job);
        when(chr.isAlive()).thenReturn(true);
        when(chr.getLevel()).thenReturn(200);
        Skill skill = mock(Skill.class);
        when(skill.getId()).thenReturn(skillId);
        when(skill.getMaxLevel()).thenReturn(25);
        when(chr.getSkills()).thenReturn(Map.of(skill, new SkillEntry((byte) 1, 25, -1L)));
        return chr;
    }

    @Test
    void upgradesRequireRealLearnedSkillsForThatJobAndRespectLocalEffectLimit() {
        Character hero = learner(Job.HERO, HERO);
        when(hero.getLevel()).thenReturn(199);
        assertTrue(VCoreCatalog.learned(hero).isEmpty());
        when(hero.getLevel()).thenReturn(200);
        assertTrue(VCoreCatalog.learned(learner(Job.DAWNWARRIOR4, HERO)).isEmpty());
        assertTrue(VCoreCatalog.learned(learner(Job.DAWNWARRIOR4, 400011105)).containsKey(10010038));
        assertTrue(VCoreCatalog.learned(learner(Job.DAWNWARRIOR4, 400011142)).containsKey(10010004));
        assertEquals(25, VCoreService.refresh(hero).get(CORE.template()).limit());
        assertEquals(CODE_NO_CONFIG, upgrade(hero, 10010004, 1, 2));
        assertEquals(CODE_OK, upgrade(hero, CORE.template(), 1, 2));
        assertEquals(2, effectiveSkillLevel(CID, HERO, 1));
        assertEquals(0, effectiveSkillLevel(CID, HERO, 0));
        assertEquals(16, points(CID));
    }

    @Test
    void batchGemSaveProjectsExactSlotBeforeChargingAndRollsBackBothSides() {
        final short slot = 150;
        Character chr = learner(Job.HERO, HERO);
        for (InventoryType type : InventoryType.values()) {
            when(chr.getInventory(type)).thenReturn(new Inventory(null, type, (short) 192));
        }
        Inventory use = chr.getInventory(InventoryType.USE);
        Item gem = new Item(2435719, slot, (short) 10);
        use.addItemFromDB(gem);
        canSave = false;
        dao.when(() -> VCoreDAO.saveAll(eq(CID), anyList(), eq(140), any(int[].class), eq(27), anyList(), any(ItemContainerVersion.class)))
                .thenAnswer(inv -> {
                    List<Pair<Item, InventoryType>> saved = inv.getArgument(5);
                    assertEquals(1, saved.size());
                    assertEquals(3, saved.get(0).getLeft().getQuantity());
                    assertEquals(slot, saved.get(0).getLeft().getPosition());
                    assertEquals(10, use.getItem(slot).getQuantity());
                    return canSave;
                });
        assertEquals(CODE_INVALID_STATE, openGemstones(chr, slot, 2435719, 7, 10, 20));
        assertEquals(20, points(CID));
        assertSame(gem, use.getItem(slot));
        canSave = true;
        gem.setFlag(ItemConstants.LOCK);
        assertEquals(CODE_INVALID_STATE, openGemstones(chr, slot, 2435719, 7, 10, 20));
        gem.setFlag((short) 0);
        assertEquals(CODE_OK, openGemstones(chr, slot, 2435719, 7, 10, 20));
        assertEquals(27, points(CID));
        assertEquals(3, use.getItem(slot).getQuantity());
        assertEquals(CODE_INVALID_STATE, openGemstones(chr, slot, 2435719, 7, 10, 20));
        assertEquals(27, points(CID));
    }

    @Test
    void batchUsesExactStackAndRejectsStaleOrOverLimitPayments() {
        assertEquals(9999, projectedPoints(9989, 12, 10, 12, 9989));
        assertEquals(21, projectedPoints(20, 1, 1, -1, -1));
        assertEquals(-1, projectedPoints(9989, 12, 11, 12, 9989));
        assertEquals(-1, projectedPoints(20, 12, 13, 12, 20));
        assertEquals(-1, projectedPoints(20, 12, 0, 12, 20));
        assertEquals(-1, projectedPoints(20, 12, Integer.MAX_VALUE, 12, 20));
        assertEquals(-1, projectedPoints(20, 11, 5, 12, 20));
        assertEquals(-1, projectedPoints(25, 7, 5, 12, 20));
        assertEquals(-1, projectedPoints(9999, 1, 1, -1, -1));
    }

    @Test
    void realJobMappingsAndPrices() {
        assertEquals(HERO, VCoreCatalog.skill(112, 10010001));
        assertEquals(0, VCoreCatalog.skill(122, 10010001));
        assertEquals(400011142, VCoreCatalog.skill(1112, 10010004));
        assertEquals(0, VCoreCatalog.skill(1112, 10010038));
        assertEquals(400011105, VCoreCatalog.skill(15112, 10010038));
        assertArrayEquals(new int[]{0, 7, 4, 4, 6, 6, 9, 9, 0},
                java.util.stream.IntStream.of(0, 1, 2, 10, 11, 20, 21, 30, 31)
                        .map(VCoreCatalog::cost).toArray());
    }

    @Test
    void uniqueUpgradeRejectsReplayAndPreservesOldRowsAndFragments() {
        assertEquals(CODE_OK, upgrade(CID, CORE, 1, 2));
        assertEquals(16, points(CID));
        assertEquals(2, displayLevel(CID, CORE));
        assertEquals(CODE_INVALID_STATE, upgrade(CID, CORE, 1, 2));
        assertEquals(CODE_INVALID_STATE, upgrade(CID, CORE, 2, 4));
        assertEquals(16, points(CID));
        assertEquals(CODE_OK, upgrade(CID, CORE, 2, 3));
        assertEquals(12, points(CID));
        assertEquals(3, displayLevel(CID, CORE));
        assertEquals(4, getCores(CID).size());
        assertEquals(140, getFragments(CID));
        assertEquals(1, getCores(CID).stream().filter(e -> e.getSlot() == VCoreCatalog.ACTIVE).count());
        assertEquals(0, getEquippedSkillBonus(CID, HERO));
    }

    @Test
    void failedPersistDoesNotChangeBalancesLevelsLocksOrMaterials() {
        canSave = false;
        assertEquals(CODE_INVALID_STATE, upgrade(CID, CORE, 1, 2));
        assertEquals(CODE_INVALID_STATE, setLock(CID, first.getInstanceId(), true));
        assertEquals(CODE_INVALID_STATE, enhance(CID, first.getInstanceId(), List.of(second.getInstanceId())));
        assertEquals(-1, decompose(CID, first.getInstanceId()));
        assertEquals(CODE_INVALID_STATE, craft(CID, OLD, 1, HERO));
        assertEquals(20, points(CID));
        assertEquals(140, getFragments(CID));
        assertEquals(1, displayLevel(CID, CORE));
        assertEquals(3, getCores(CID).size());
        assertEquals(0, findById(CID, first.getInstanceId()).getLock());
        assertEquals(0, findById(CID, first.getInstanceId()).getExp());
    }

    @Test
    void legacyDecomposeUsesOnlyTheSelectedInstanceAndIsAtomic() {
        int a = first.getInstanceId();
        int b = second.getInstanceId();
        assertNotEquals(a, b);
        assertEquals(-1, decompose(CID, OLD));
        assertEquals(-1, decomposeBatch(CID, List.of(a, a)));
        assertEquals(-1, decomposeBatch(CID, List.of(a, locked.getInstanceId())));
        assertEquals(3, getCores(CID).size());
        int pieces = decompose(CID, a);
        assertTrue(pieces > 0);
        assertEquals(-1, decompose(CID, a));
        assertNull(findById(CID, a));
        assertNotNull(findById(CID, b));
        assertEquals(2, getCores(CID).size());
        assertEquals(140 + pieces, getFragments(CID));
        assertEquals(20, points(CID));
    }

    @Test
    void materialsCannotBeLockedRepeatedMissingOrTheTarget() {
        int a = first.getInstanceId();
        int b = second.getInstanceId();
        assertEquals(CODE_NO_MATERIAL, enhance(CID, a, List.of()));
        assertEquals(CODE_INVALID_STATE, enhance(CID, a, List.of(a)));
        assertEquals(CODE_INVALID_STATE, enhance(CID, a, List.of(b, b)));
        assertEquals(CODE_INVALID_STATE, enhance(CID, a, List.of(b, -8)));
        assertEquals(CODE_INVALID_STATE, enhance(CID, a, List.of(locked.getInstanceId())));
        assertEquals(CODE_OK, setLock(CID, a, true));
        assertEquals(CODE_LOCKED, enhance(CID, a, List.of(b)));
        assertEquals(3, getCores(CID).size());
        assertEquals(CODE_OK, setLock(CID, a, false));
        assertEquals(CODE_OK, enhance(CID, a, List.of(b)));
        assertNull(findById(CID, b));
        assertTrue(findById(CID, a).getExp() > 0);
        assertNotNull(findById(CID, locked.getInstanceId()));
    }

    @Test
    void craftRetainsRealSkillAndSpendsOnlyOldFragments() {
        assertEquals(CODE_INVALID_STATE, craft(CID, OLD, 1, 0));
        assertEquals(CODE_NO_MATERIAL, craft(CID, OLD, 2, HERO));
        assertEquals(CODE_OK, craft(CID, OLD, 1, HERO));
        assertEquals(HERO, getCores(CID).get(3).getSkill1());
        assertEquals(0, getFragments(CID));
        assertEquals(20, points(CID));
    }
}
