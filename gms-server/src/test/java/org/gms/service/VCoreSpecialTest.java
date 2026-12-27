package org.gms.service;

import org.gms.client.Character;
import org.gms.client.Job;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.inventory.VCoreSkillEntry;
import org.gms.combat.stat.CombatStatModifier;
import org.gms.combat.stat.CombatStatType;
import org.gms.dao.VCoreDAO;
import org.gms.model.pojo.SkillEntry;
import org.gms.server.TimerManager;
import org.gms.server.StatEffect;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import static org.gms.service.VCoreService.*;
import static org.gms.service.VCoreSpecialRules.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class VCoreSpecialTest {
    private static final int CID = -808117;
    private static final int DAMAGE = 30000000;
    private static final int IMMUNE = 30000017;
    private static final long START = 1_800_000_000_000L;
    private MockedStatic<VCoreDAO> dao;
    private List<VCoreSkillEntry> stored;
    private int balance;
    private boolean save;

    @BeforeEach
    void load() {
        VCoreService.clear(CID);
        stored = new ArrayList<>();
        balance = 100;
        save = true;
        dao = mockStatic(VCoreDAO.class);
        dao.when(() -> VCoreDAO.loadAll(eq(CID), anyInt(), any(), any(), any(), any())).thenAnswer(inv -> {
            Consumer<List<VCoreSkillEntry>> cores = inv.getArgument(2);
            IntConsumer fragments = inv.getArgument(3);
            Consumer<int[]> slots = inv.getArgument(4);
            IntConsumer points = inv.getArgument(5);
            cores.accept(stored.stream().map(VCoreSkillEntry::snapshot).toList());
            fragments.accept(70);
            slots.accept(new int[SLOT_MAX]);
            points.accept(balance);
            return true;
        });
        dao.when(() -> VCoreDAO.saveAll(eq(CID), anyList(), eq(70), any(int[].class), anyInt(), isNull()))
                .thenAnswer(inv -> {
                    if (!save) return false;
                    List<VCoreSkillEntry> rows = inv.getArgument(1);
                    stored = rows.stream().map(VCoreSkillEntry::snapshot).toList();
                    balance = inv.getArgument(4);
                    return true;
                });
        assertTrue(loadOnce(CID));
    }

    @AfterEach
    void discard() {
        VCoreService.clear(CID);
        dao.close();
    }

    private int change(int op, int id, int price, int active, long expiry, long now) {
        synchronized (guard(CID)) {
            return VCoreSpecial.changeAt(CID, op, id, price, active, expiry, now);
        }
    }

    @Test
    void opensOnlyOnceSwitchesOneAtATimeAndRenewsExpiredAsInactive() {
        long end = START + 7 * DAY;
        assertEquals(CODE_INVALID_STATE, change(2, DAMAGE, 0, 0, 0, START));
        assertEquals(CODE_OK, change(2, DAMAGE, 14, 0, 0, START));
        assertEquals(86, points(CID));
        assertEquals(CODE_INVALID_STATE, change(2, DAMAGE, 14, 0, 0, START));
        assertEquals(CODE_OK, change(4, DAMAGE, 0, 0, end, START));
        assertEquals(CODE_OK, change(2, IMMUNE, 14, DAMAGE, 0, START));
        assertEquals(CODE_INVALID_STATE, change(4, IMMUNE, 0, 0, end, START));
        assertEquals(CODE_OK, change(4, IMMUNE, 0, DAMAGE, end, START));
        assertEquals(IMMUNE, VCoreSpecial.selected(stored, end - 1));
        assertEquals(0, VCoreSpecial.selected(stored, end));
        assertEquals(CODE_INVALID_STATE, change(4, IMMUNE, 0, 0, end, end));
        assertEquals(CODE_INVALID_STATE, change(3, IMMUNE, 47, 0, end, end));
        assertEquals(CODE_OK, change(3, IMMUNE, 48, 0, end, end));
        assertEquals(24, points(CID));
        assertEquals(0, VCoreSpecial.selected(stored, end));
        assertEquals(end + 30 * DAY, stored.get(1).getDateExpire());
        assertEquals(CODE_OK, change(4, IMMUNE, 0, 0, end + 30 * DAY, end));
        assertEquals(CODE_OK, change(5, IMMUNE, 0, IMMUNE, end + 30 * DAY, end));
        assertEquals(0, VCoreSpecial.selected(stored, end));
        assertEquals(70, getFragments(CID));
    }

    @Test
    void failedSaveAndInsufficientBalanceLeaveNoPartiallyPublishedState() {
        save = false;
        assertEquals(CODE_INVALID_STATE, change(2, DAMAGE, 14, 0, 0, START));
        assertTrue(getCores(CID).isEmpty());
        assertEquals(100, points(CID));
        save = true;
        balance = 13;
        VCoreService.clear(CID);
        assertTrue(loadOnce(CID));
        assertEquals(CODE_NO_POINTS, change(2, DAMAGE, 14, 0, 0, START));
        assertEquals(13, points(CID));
        assertTrue(getCores(CID).isEmpty());
    }

    @Test
    void missingRuneTemplateCannotChargePoints() {
        try (var skills = mockStatic(SkillFactory.class)) {
            assertEquals(CODE_NO_CONFIG, change(2, 30000021, 14, 0, 0, START));
            assertEquals(CODE_NO_CONFIG, change(3, 30000021, 48, 0, 0, START));
            assertEquals(100, points(CID));
            assertTrue(getCores(CID).isEmpty());
        }
    }

    @Test
    void runeRequiresBothTemplatesAndProcsOnlyOnceOnVerifiedCompletion() {
        Skill learned = mock(Skill.class);
        when(learned.getId()).thenReturn(400011001);
        when(learned.getMaxLevel()).thenReturn(30);
        Character chr = hero(learned);
        try (var skills = mockStatic(SkillFactory.class); var timers = mockStatic(TimerManager.class)) {
            TimerManager timer = mock(TimerManager.class);
            timers.when(TimerManager::getInstance).thenReturn(timer);
            var stone = mock(Skill.class);
            var effect = mock(StatEffect.class);
            when(stone.getId()).thenReturn(VCoreRune.SKILL);
            when(stone.getMaxLevel()).thenReturn(1);
            when(stone.getEffect(1)).thenReturn(effect);
            when(effect.getDuration()).thenReturn(180_000);
            skills.when(() -> SkillFactory.getSkill(VCoreRune.SKILL)).thenReturn(stone);
            assertEquals(CODE_NO_CONFIG, VCoreSpecial.change(chr, 2, 30000021, 14, 0, 0));
            skills.when(() -> SkillFactory.getSkill(400007007)).thenReturn(learned);
            assertEquals(CODE_OK, VCoreSpecial.change(chr, 2, 30000021, 14, 0, 0));
            assertEquals(CODE_OK, VCoreSpecial.change(chr, 4, 30000021, 0, 0, stored.getFirst().getDateExpire()));
            VCoreSpecial.kill(chr);
            VCoreSpecial.skill(chr);
            assertEquals(0, VCoreSpecial.experiencePercent(chr));
            VCoreSpecial.rune(chr);
            assertEquals(50, VCoreSpecial.experiencePercent(chr));
            long cooldown = readyAt(stored.getFirst());
            VCoreSpecial.rune(chr);
            assertEquals(cooldown, readyAt(stored.getFirst()));
            assertEquals(86, points(CID));
        }
    }

    @Test
    void renewalUsesRemainingWholeMinutesAndOneHourMinimum() {
        assertEquals(0, extensionCost(START + 30 * DAY - 3_599_999, START));
        assertEquals(1, extensionCost(START + 30 * DAY - 3_600_000, START));
        assertEquals(37, extensionCost(START + 7 * DAY, START));
        assertEquals(48, extensionCost(START - DAY, START));
    }

    @Test
    void allEighteenRulesUseTheCorrectVerifiedEvents() {
        assertEquals(18, all().size());
        for (Rule rule : all().values()) {
            assertTrue(rule.verified());
            Counter counter = new Counter(START);
            Trigger type = switch (rule.trigger()) {
                case SAME_MOB, CHANCE -> Trigger.ATTACK;
                default -> rule.trigger();
            };
            long now = START + rule.cooldown();
            int amount = Math.max(1, rule.count());
            assertFalse(counter.matches(rule, type, amount, 12, now, now + 1, () -> 0));
            assertTrue(counter.matches(rule, type, amount, 12, now, now, () -> 0));
        }
        assertEquals(700, VCoreSpecial.reducedDuration(1000, 30));
        assertEquals(751, VCoreSpecial.reducedDuration(1001, 25));
        assertEquals(1, VCoreSpecial.reducedDuration(1, 20));
    }

    @Test
    void countersResetOnTargetChangeAndElapsedWindow() {
        Rule rule = get(30000002);
        Counter counter = new Counter(START);
        assertFalse(counter.matches(rule, Trigger.ATTACK, 799, 12, START, 0, () -> 0));
        assertFalse(counter.matches(rule, Trigger.ATTACK, 1, 13, START, 0, () -> 0));
        assertFalse(counter.matches(rule, Trigger.ATTACK, 799, 13, START + 30_000, 0, () -> 0));
        assertTrue(counter.matches(rule, Trigger.ATTACK, 1, 13, START + 30_001, 0, () -> 0));
        Rule chance = get(30000008);
        assertFalse(counter.matches(chance, Trigger.ATTACK, 1000, 12, START, 0, () -> 0.001));
        assertTrue(counter.matches(chance, Trigger.ATTACK, 1, 12, START, 0, () -> 0.0009));
        Rule heal = get(30000016);
        assertFalse(counter.matches(heal, Trigger.SKILL, 1, 0, START + 29_999, 0, () -> 0));
        assertTrue(counter.matches(heal, Trigger.SKILL, 1, 0, START + 30_000, 0, () -> 0));
    }

    private Character hero(Skill skill) {
        Character hero = mock(Character.class);
        when(hero.getId()).thenReturn(CID);
        when(hero.getJob()).thenReturn(Job.HERO);
        when(hero.getLevel()).thenReturn(200);
        when(hero.isAlive()).thenReturn(true);
        when(hero.getSkills()).thenReturn(Map.of(skill, new SkillEntry((byte) 1, 30, -1L)));
        return hero;
    }

    @Test
    void activationRequiresTemplateProcRequiresCommittedCooldownAndLogoutPreservesIt() {
        Skill learned = mock(Skill.class);
        when(learned.getId()).thenReturn(400011001);
        when(learned.getMaxLevel()).thenReturn(30);
        Character hero = hero(learned);
        try (var skills = mockStatic(SkillFactory.class); var timers = mockStatic(TimerManager.class)) {
            TimerManager timer = mock(TimerManager.class);
            timers.when(TimerManager::getInstance).thenReturn(timer);
            assertEquals(CODE_NO_CONFIG, VCoreSpecial.change(hero, 2, DAMAGE, 14, 0, 0));
            skills.when(() -> SkillFactory.getSkill(400007002)).thenReturn(learned);
            assertEquals(CODE_OK, VCoreSpecial.change(hero, 2, DAMAGE, 14, 0, 0));
            long expiry = stored.get(0).getDateExpire();
            assertEquals(CODE_OK, VCoreSpecial.change(hero, 4, DAMAGE, 0, 0, expiry));
            List<CombatStatModifier> stats = new ArrayList<>();
            save = false;
            for (int i = 0; i < 120; i++) VCoreSpecial.kill(hero);
            VCoreSpecial.modifiers(hero, stats);
            assertTrue(stats.isEmpty());
            save = true;
            for (int i = 0; i < 120; i++) VCoreSpecial.kill(hero);
            VCoreSpecial.modifiers(hero, stats);
            assertTrue(stats.stream().anyMatch(m -> m.type() == CombatStatType.DAM_R && m.value() == 20));
            long ready = readyAt(stored.get(0));
            assertTrue(ready > System.currentTimeMillis());
            VCoreSpecial.leave(hero);
            VCoreService.clear(CID);
            assertTrue(loadOnce(CID));
            VCoreService.ensureInitialCores(hero, List.of(400011001));
            stats.clear();
            for (int i = 0; i < 120; i++) VCoreSpecial.kill(hero);
            VCoreSpecial.modifiers(hero, stats);
            assertTrue(stats.isEmpty());
            assertEquals(ready, readyAt(stored.get(0)));
        }
    }

    @Test
    void temporaryLegacyLevelsCannotBePurchasedAsPermanentProgress() {
        VCoreService.clear(CID);
        int skill = 400011001;
        var core = new VCoreCatalog.Core(10010001, skill, 1, 30);
        var temporary = new VCoreSkillEntry(10011001, 20, 0, skill, 0, 0, -1L, 2, 0, 0);
        var expired = new VCoreSkillEntry(10011002, 10, 0, skill, 0, 0, 1L, 2, 1, 1);
        var expiredBoost = new VCoreSkillEntry(20000001, 40, 0, skill, 0, 0, 1L, 2, 2, 0);
        stored = List.of(temporary, expired, expiredBoost);
        assertTrue(loadOnce(CID));
        assertEquals(20, getEquippedSkillBonus(CID, skill));
        assertEquals(0, getBoostFinalDamagePercent(CID, skill));
        assertEquals(0, getBoostIgnorePdr(CID, skill));
        assertEquals(21, displayLevel(CID, core));
        assertEquals(1, permanentLevel(CID, core));
        assertEquals(CODE_INVALID_STATE, upgrade(CID, core, 21, 22));
        assertEquals(100, points(CID));
        assertEquals(CODE_OK, upgrade(CID, core, 1, 2));
        assertEquals(96, points(CID));
        assertEquals(2, permanentLevel(CID, core));
        assertEquals(21, displayLevel(CID, core));
        assertEquals(2, VCoreCatalog.level(core, stored));
    }

    @Test
    void grantFifthChecksLiveJobSkipsMissingTemplatesAndNeverResetsExistingLevels() {
        var learned = mock(Skill.class);
        when(learned.getId()).thenReturn(400011001);
        when(learned.getMaxLevel()).thenReturn(25);
        Character chr = hero(learned);
        Map<Skill, SkillEntry> book = new java.util.LinkedHashMap<>();
        book.put(learned, new SkillEntry((byte) 25, 25, -1L));
        when(chr.getSkills()).thenReturn(book);
        doAnswer(inv -> {
            Skill key = inv.getArgument(0);
            assertFalse(book.containsKey(key));
            book.put(key, new SkillEntry(inv.<Byte>getArgument(1), inv.<Integer>getArgument(2), inv.<Long>getArgument(3)));
            return null;
        }).when(chr).changeSkillLevel(any(Skill.class), anyByte(), anyInt(), anyLong());
        try (var skills = mockStatic(SkillFactory.class)) {
            skills.when(() -> SkillFactory.getSkill(400011001)).thenReturn(learned);
            for (int skillId : new int[] {400011073, 400011124}) {
                var template = mock(Skill.class);
                when(template.getId()).thenReturn(skillId);
                when(template.getMaxLevel()).thenReturn(25);
                skills.when(() -> SkillFactory.getSkill(skillId)).thenReturn(template);
            }
            assertEquals(0, grantFifth(chr, -1234));
            when(chr.getLevel()).thenReturn(199);
            assertEquals(0, grantFifth(chr, 112));
            when(chr.getLevel()).thenReturn(200);
            assertEquals(2, grantFifth(chr, 112));
            assertEquals(0, grantFifth(chr, 112));
            assertEquals(List.of(400011001, 400011073, 400011124), book.keySet().stream().map(Skill::getId).toList());
            assertEquals(25, book.get(learned).skillLevel);
            for (var e : book.entrySet()) {
                if (e.getKey() == learned) continue;
                assertEquals(1, e.getValue().skillLevel);
                assertEquals(25, e.getValue().masterLevel);
                assertEquals(-1L, e.getValue().expiration);
            }
            var linked = mock(Skill.class);
            when(linked.getId()).thenReturn(400011002);
            when(linked.getMaxLevel()).thenReturn(1);
            skills.when(() -> SkillFactory.getSkill(400011002)).thenReturn(linked);
            assertEquals(0, grantFifth(chr, 112));
            assertEquals(1, book.get(linked).skillLevel);
            assertEquals(1, book.get(linked).masterLevel);
        }
    }

    @Test
    void localFinalEvanAndOtherMissingJobsUseActual282Links() {
        assertArrayEquals(new int[0], VCoreCatalog.grantSkills(2217));
        assertArrayEquals(new int[]{400021012, 400021046, 400021073, 400021095}, VCoreCatalog.grantSkills(2218));
        assertArrayEquals(new int[]{400011142, 400011055, 400011088, 400011048}, VCoreCatalog.grantSkills(1112));
        assertArrayEquals(new int[]{400011144, 400011031, 400010070, 400011121}, VCoreCatalog.grantSkills(2112));
        assertArrayEquals(new int[]{400020046, 400020051}, VCoreCatalog.linked(10020015));
        assertArrayEquals(new int[]{400011002}, VCoreCatalog.linked(10010001));
        assertArrayEquals(new int[]{400041095}, VCoreCatalog.linked(10040010));
    }
}
