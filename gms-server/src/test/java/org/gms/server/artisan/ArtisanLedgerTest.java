package org.gms.server.artisan;

import com.alibaba.fastjson2.JSON;
import org.gms.server.artisan.ArtisanLedger.Hunt;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.function.IntSupplier;

import static org.gms.server.artisan.ArtisanLedger.*;
import static org.gms.server.artisan.ArtisanLedger.Hunt.*;
import static org.gms.server.artisan.ArtisanLedger.Result.*;
import static org.junit.jupiter.api.Assertions.*;

/** 只调用账本接口，固定结算时刻和抽取结果，不接数据库或地图。 */
class ArtisanLedgerTest {
    // 上海 2026-01-05 周一 04:00，和 JVM 的默认时区无关。
    private static final Instant MONDAY = Instant.parse("2026-01-04T20:00:00Z");
    private static final IntSupplier NO_ROLL = () -> fail("不应消耗抽取次数");

    private static ArtisanLedger reload(ArtisanLedger ledger, Instant time) {
        return read(ledger.account(), ledger.role(), time);
    }

    /** 通过正式存档格式准备边界库存，避免用被测成本表反算预期。 */
    private static ArtisanLedger stock(String role, int... pairs) {
        int[] data = JSON.parseObject(read(null, null, MONDAY).account(), int[].class);
        for (int i = 0; i < pairs.length; i += 2) data[pairs[i]] = pairs[i + 1];
        return read(JSON.toJSONString(data), role, MONDAY);
    }

    private static void assertBalance(ArtisanLedger ledger, int... pairs) {
        for (int i = 0; i < pairs.length; i += 2) {
            assertEquals(pairs[i + 1], ledger.get(pairs[i]), "账本下标 " + pairs[i]);
        }
    }

    @Test
    void fiveDaysOfFieldDutyGiveExactlyTheWeeklyEconomy() {
        ArtisanLedger ledger = read(null, null, MONDAY);
        assertEquals(300, ledger.get(ENERGY));
        for (int day = 0; day < 5; day++) {
            Instant now = MONDAY.plus(day, ChronoUnit.DAYS);
            ledger = reload(ledger, now);
            assertEquals(DUTY, ledger.fieldDuty());
            assertEquals(60, ledger.activity());
            assertEquals(day + 1, ledger.get(BOXES));
            assertEquals((day * 2 + 1) / 3, ledger.get(STAR));
            ledger = reload(ledger, now);
            assertEquals(DUTY, ledger.fieldDuty());
            assertEquals(90, ledger.activity());
            assertEquals((day * 2 + 2) / 3, ledger.get(STAR));
            assertEquals(LIMIT, ledger.fieldDuty());
            assertBalance(ledger, BOXES, day + 1, DAILY, 2, WEEKLY, (day + 1) * 2);
        }
        ledger = reload(ledger, MONDAY.plus(5, ChronoUnit.DAYS));
        assertEquals(LIMIT, ledger.fieldDuty());
        assertBalance(ledger, DAILY, 0, WEEKLY, 10, BOXES, 5, UPGRADE, 40, FORGE, 20,
                TICKETS, 40, LEAVES, 550, CREDIT, 270, STAR, 3, ENERGY, 900);
        // 勤务已满也能兑现未用的定向资格，不能再拿一份勤务资源。
        assertEquals(OK, ledger.select(H04));
        assertEquals(MATERIAL, ledger.clear(H04, () -> 99));
        assertEquals(LIMIT, ledger.clear(H12, NO_ROLL));
        assertBalance(ledger, SEAL, 2, CREDIT, 270, WEEKLY, 10, DAILY, 0, BOXES, 5);
    }

    @Test
    void mondayFourResetsLimitsButKeepsTargetsMaterialsAndPity() {
        Instant before = MONDAY.minusNanos(1);
        ArtisanLedger ledger = read(null, null, before);
        assertEquals(OK, ledger.select(H04));
        assertEquals(MATERIAL, ledger.clear(H04, () -> 12));
        assertEquals(DUTY, ledger.fieldDuty());
        assertEquals(OK, ledger.select(H14));
        assertEquals(ATTUNED, ledger.advance(0, 45, true));
        ArtisanLedger sameDay = reload(ledger, before);
        assertEquals(100, sameDay.activity());
        assertBalance(sameDay, DAILY, 2, WEEKLY, 2, BOXES, 1, FAMILIES, 1,
                CRAFTS, 1, SCOUT, 2, DAILY_BOSSES, 1, ENERGY, 260);
        ArtisanLedger next = reload(sameDay, MONDAY);
        assertBalance(next, DAILY, 0, WEEKLY, 0, BOXES, 0, FAMILIES, 0, CRAFTS, 0,
                SCOUT, 0, DAILY_BOSSES, 0, ENERGY, 560, SEAL, 2, UPGRADE, 4, CREDIT, 44);
        assertTrue(next.chosen(H14));
        assertEquals(1, next.step());
        assertEquals(1, next.miss(H04));
        assertEquals(1, next.material(H04));
        assertEquals(next.account(), reload(next, MONDAY).account());
        assertThrows(IllegalStateException.class, () -> reload(next, before));
        assertEquals(900, reload(next, MONDAY.plus(40, ChronoUnit.DAYS)).get(ENERGY));
    }

    @Test
    void dailyResetPreservesWeeklyFamilyLockAndRejectsDuplicateClears() {
        ArtisanLedger ledger = read(null, null, MONDAY);
        assertEquals(OK, ledger.select(H11));
        assertEquals(PAPER, ledger.clear(H11, () -> 7));
        String afterFirst = ledger.account();
        assertEquals(LIMIT, ledger.clear(H11, NO_ROLL));
        assertEquals(afterFirst, ledger.account());
        assertEquals(OK, ledger.select(H04));
        assertEquals(LIMIT, ledger.select(H14));
        assertTrue(ledger.chosen(H04));
        assertEquals(DUTY, ledger.clear(H12, NO_ROLL));
        assertTrue(ledger.chosen(H04));
        assertEquals(PAPER, ledger.clear(H04, () -> 11));
        assertBalance(ledger, SEAL, 4, FAMILIES, 3, TARGET, 0, DAILY, 2, BOXES, 1);
        assertEquals(0, ledger.material(H12));
        Instant tuesday = MONDAY.plus(1, ChronoUnit.DAYS);
        assertEquals(LIMIT, reload(ledger, tuesday.minusNanos(1)).clear(H11, NO_ROLL));
        ArtisanLedger next = reload(ledger, tuesday);
        assertBalance(next, DAILY_BOSSES, 0, DAILY, 0, FAMILIES, 3, WEEKLY, 2, BOXES, 1);
        for (Hunt h : Hunt.values()) assertEquals(LIMIT, next.select(h));
        assertEquals(DUTY, next.clear(H11, NO_ROLL));
        assertEquals(1, next.papers(H11));
        assertBalance(next, SEAL, 4, WEEKLY, 3, STAR, 1);
    }

    @Test
    void switchingAndCancellingTargetsNeitherSharesNorErasesMisses() {
        ArtisanLedger ledger = read(null, null, MONDAY);
        ledger.select(H11);
        ledger.select(H12);
        assertEquals(DUTY, ledger.clear(H11, NO_ROLL));
        assertEquals(0, ledger.miss(H11));
        assertEquals(MATERIAL, ledger.clear(H12, () -> 8));
        ledger = reload(ledger, MONDAY.plus(7, ChronoUnit.DAYS));
        ledger.select(H12);
        assertEquals(OK, ledger.select(null));
        assertEquals(DUTY, ledger.clear(H12, NO_ROLL));
        assertFalse(ledger.locked(H12));
        assertEquals(LIMIT,ledger.select(H12));
        ledger.select(H11);
        assertEquals(MATERIAL, ledger.clear(H11, () -> 99));
        ledger = reload(ledger, MONDAY.plus(14, ChronoUnit.DAYS));
        ledger.select(H12);
        assertEquals(PAPER, ledger.clear(H12, () -> 0));
        assertEquals(1, ledger.miss(H11));
        assertEquals(0, ledger.miss(H12));
        assertEquals(2, ledger.material(H12));
        assertEquals(1, ledger.papers(H12));
    }

    @Test
    void sixthAndEighthWinsGuaranteeOnePaperWithoutRollingAgain() {
        for (Hunt h : Hunt.values()) {
            int limit = h == H04 ? 6 : 8;
            ArtisanLedger ledger = read(null, null, MONDAY);
            for (int win = 1; win <= limit; win++) {
                ledger = reload(ledger, MONDAY.plus((win - 1) * 7L, ChronoUnit.DAYS));
                assertEquals(OK, ledger.select(h));
                if (win < limit) {
                    assertEquals(MATERIAL, ledger.clear(h, () -> 99));
                    assertEquals(win, ledger.miss(h));
                    assertEquals(0, ledger.papers(h));
                } else {
                    assertEquals(PAPER, ledger.clear(h, NO_ROLL));
                    assertEquals(0, ledger.miss(h));
                    assertEquals(1, ledger.papers(h));
                }
                assertEquals(win, ledger.material(h));
                assertBalance(ledger, SEAL, win * 2, TARGET, 0);
            }
        }
    }

    @Test
    void productionAwardsOneBoxAndLearningIsPersonalButStockIsShared() {
        ArtisanLedger ledger = stock(null, UPGRADE, 4, CREDIT, 10, ENERGY, 90);
        ledger.select(H14);
        assertEquals(PAPER, ledger.clear(H14, () -> 0));
        assertEquals(30, ledger.activity());
        assertEquals(ATTUNED, ledger.advance(0, 45, true));
        assertEquals(45, ledger.activity());
        assertEquals(LEARNED, ledger.learn(H14));
        assertEquals(60, ledger.activity());
        assertBalance(ledger, ENERGY, 0, BOXES, 1, CRAFTS, 2, UPGRADE, 6, CREDIT, 42);
        assertEquals(0, ledger.material(H14));
        assertEquals(0, ledger.papers(H14));
        assertEquals(16, ledger.marks());
        assertEquals(LIMIT, ledger.learn(H14));
        ArtisanLedger other = read(ledger.account(), null, MONDAY);
        assertEquals(SHORT, other.learn(H14));
        assertFalse(other.learned(H14));
        assertEquals(0, other.step());
        assertEquals(ledger.account(), other.account());
        assertTrue(reload(ledger, MONDAY).learned(H14));
        for (int missing : new int[]{OFFSET + 1, OFFSET + 2, ENERGY}) {
            ArtisanLedger shortOne = stock(null, OFFSET + 1, 1, OFFSET + 2, 1, ENERGY, 50,
                    missing, missing == ENERGY ? 49 : 0);
            String before = shortOne.account();
            assertEquals(SHORT, shortOne.learn(H04));
            assertEquals(before, shortOne.account());
            assertEquals(0, shortOne.marks());
        }
    }

    @Test
    void dSixConsumesExactly280Tickets4000LeavesAnd550Credit() {
        ArtisanLedger ledger = stock(null, TICKETS, 280, LEAVES, 4000, CREDIT, 550);
        int[] tickets = {255, 230, 205, 180, 120, 0};
        int[] leaves = {3900, 3700, 3400, 3000, 2000, 0};
        int[] credit = {530, 490, 430, 340, 200, 0};
        for (int i = 0; i < 6; i++) {
            assertEquals(FORGED, ledger.forge(i, true));
            ledger = reload(ledger, MONDAY);
            assertEquals(i + 1, ledger.tier());
            assertEquals(CHANGED, ledger.forge(i, true));
            assertBalance(ledger, TICKETS, tickets[i], LEAVES, leaves[i], CREDIT, credit[i]);
        }
        assertEquals(LIMIT, ledger.forge(6, true));
        assertArrayEquals(new int[]{0, 1, 2, 4, 7, 11, 16}, ALL);
        assertArrayEquals(new int[]{0, 0, 10, 30, 60, 110, 160}, LIFE);
    }

    @Test
    void elevenWeaponStepsEnforceLevelCostAndEnergyRecovery() {
        ArtisanLedger ledger = stock(null, UPGRADE, 1840, FORGE, 800, SEAL, 42, CREDIT, 1120, ENERGY, 900);
        int[] levels = {45, 70, 79, 90, 105, 120, 130, 140, 145, 160, 200};
        int[] cumulative = {4, 16, 40, 80, 140, 240, 380, 580, 860, 1260, 1840};
        int[] permille = {10, 20, 25, 30, 40, 50, 55, 60, 70, 80, 100};
        for (int i = 0; i < levels.length; i++) {
            String before = ledger.account();
            assertEquals(SHORT, ledger.advance(i, levels[i] - 1, true));
            assertEquals(before, ledger.account());
            if (i == 10) {
                assertEquals(60, ledger.get(ENERGY));
                assertEquals(SHORT, ledger.advance(i, 200, true));
                assertEquals(before, ledger.account());
                ledger = reload(ledger, MONDAY.plus(1, ChronoUnit.DAYS));
            }
            assertEquals(ATTUNED, ledger.advance(i, levels[i], true));
            assertEquals(CHANGED, ledger.advance(i, levels[i], true));
            assertEquals(i + 1, ledger.step());
            assertEquals(1840 - cumulative[i], ledger.get(UPGRADE));
            assertEquals(permille[i], W[i][6]);
        }
        assertBalance(ledger, UPGRADE, 0, FORGE, 0, SEAL, 0, CREDIT, 0, ENERGY, 160);
        assertEquals(LIMIT, ledger.advance(11, 200, true));
    }

    @Test
    void wrongWeaponStaleDialogOrOneMissingResourceNeverCharges() {
        for (int missing : new int[]{TICKETS, LEAVES, CREDIT, UPGRADE, FORGE, SEAL, ENERGY}) {
            ArtisanLedger ledger = stock("[5,10,0]", TICKETS, 120, LEAVES, 2000, CREDIT, 320,
                    UPGRADE, 580, FORGE, 310, SEAL, 16, ENERGY, 200, missing, 0);
            String before = ledger.account();
            assertEquals(WRONG, ledger.forge(5, false));
            assertEquals(WRONG, ledger.advance(10, 200, false));
            assertEquals(CHANGED, ledger.forge(4, true));
            assertEquals(CHANGED, ledger.advance(9, 200, true));
            if (missing == TICKETS || missing == LEAVES || missing == CREDIT) {
                assertEquals(SHORT, ledger.forge(5, true));
            }
            if (missing != TICKETS && missing != LEAVES) {
                assertEquals(SHORT, ledger.advance(10, 200, true));
            }
            assertEquals(before, ledger.account());
            assertEquals("[5,10,0]", ledger.role());
        }
    }

    @Test
    void malformedOrOutOfRangeSaveCannotSilentlyResetProgress() {
        assertThrows(IllegalStateException.class, () -> read("[]", null, MONDAY));
        for (String role : new String[]{"[0,0]", "[0,0,0,0]", "[-1,0,0]", "[7,0,0]", "[0,12,0]", "[0,0,32]"}) {
            assertThrows(IllegalStateException.class, () -> read(null, role, MONDAY));
        }
        for (int[] pair : new int[][]{{DAILY, 3}, {WEEKLY, 11}, {FAMILIES, 4}, {TARGET, 6}, {BOXES, 6},
                {ENERGY, 901}, {SCOUT, 3}, {CRAFTS, 3}, {DAILY_BOSSES, 32}, {TICKETS, -1}, {CREDIT, 1000001},
                {OFFSET, 6}, {OFFSET + 3, 8}}) {
            assertThrows(IllegalStateException.class, () -> stock(null, pair));
        }
        ArtisanLedger full = stock("[6,11,31]", TICKETS, 999999, CREDIT, 1000000);
        assertEquals(DUTY, full.fieldDuty());
        assertBalance(full, CREDIT, 1000000, TICKETS, 1000000);
        assertTrue(full.account().length() <= 255);
        assertEquals(full.account(), reload(full, MONDAY).account());
    }
}
