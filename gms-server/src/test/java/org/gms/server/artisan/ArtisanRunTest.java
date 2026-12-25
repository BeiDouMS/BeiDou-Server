package org.gms.server.artisan;

import org.gms.client.Character;
import org.gms.scripting.event.EventInstanceManager;
import org.gms.server.artisan.ArtisanLedger.Hunt;
import org.gms.server.life.Monster;
import org.gms.server.maps.MapleMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

/** 时间边界用纳秒直接推进。结算调用由 Mockito 截获，不需要服务端或数据库。 */
class ArtisanRunTest {
    private static final long SECOND = 1_000_000_000L;
    private static final int FIELD = 272030400, BODY = 8860000;

    // 固定现场脚本名、地图和本体三元组，避免把生产表本身当成预期值。
    @ParameterizedTest
    @CsvSource({
            "H04, AKAYRUMBattle, 272030400, 8860000",
            "H11, VONBONBattle,  105200111, 8910100",
            "H12, PIERREBattle,  105200211, 8900100",
            "H13, CQBattle,      105200311, 8920100",
            "H14, VELLUMBattle,  105200411, 8930100"
    })
    void onlyRealBodyInItsBattleOnFirstClear(Hunt hunt, String script, int field, int body) {
        assertEquals(hunt, Hunt.forScript(script));
        var run = new ArtisanRun(script);
        run.join(1, 0);
        run.contribute(1, SECOND);
        assertTrue(run.close(field + 1, body, true, true, 2 * SECOND).isEmpty());
        assertTrue(run.close(field, body + 1, true, true, 3 * SECOND).isEmpty());
        assertTrue(run.close(field, body, false, true, 4 * SECOND).isEmpty());
        assertTrue(run.close(field, body, true, false, 5 * SECOND).isEmpty());
        assertEquals(Set.of(1), run.close(field, body, true, true, 6 * SECOND));
        run.join(2, 7 * SECOND);
        run.contribute(2, 8 * SECOND);
        assertTrue(run.close(field, body, true, true, 9 * SECOND).isEmpty());
    }

    @Test
    void rejectInstanceNameOtherScriptAndFallbackEvenWithMatchingMapAndBody() {
        for (String name : new String[]{null, "", "0_EXAMPLE", "AKAYRUM2", "ArkariumBattle",
                "akayrumbattle", "AKAYRUMBattle.js", "CQBattle"}) {
            var run = new ArtisanRun(name);
            run.join(1, 0);
            run.contribute(1, SECOND);
            assertTrue(run.close(FIELD, BODY, true, true, 2 * SECOND).isEmpty(), name);
        }
    }

    @Test
    void firstPresentAttackerStartsClockAndFreezesRosterAfterLongWait() {
        var run = new ArtisanRun("AKAYRUMBattle");
        run.join(1, 0);
        run.join(2, 0);
        run.join(3, 0);
        run.leave(2, SECOND);
        run.contribute(2, 2 * SECOND);
        run.contribute(99, 3 * SECOND);
        long start = 3600 * SECOND;
        run.join(4, start - SECOND);
        run.contribute(1, start);
        run.join(2, start + SECOND); // 开打时已不在场
        run.join(5, start + SECOND); // 开打后才加入
        for (int id : new int[]{2, 4, 5}) run.contribute(id, start + 2 * SECOND);
        run.leave(1, start + 9 * SECOND);
        assertEquals(Set.of(4), run.close(FIELD, BODY, true, true, start + 10 * SECOND));
    }

    @Test
    void reentryAccumulatesOnlyOnlineIntervalsWithInclusiveSixtyPercentCutoff() {
        var run = new ArtisanRun("AKAYRUMBattle");
        for (int id = 1; id <= 3; id++) run.join(id, 0);
        for (int id = 1; id <= 3; id++) run.contribute(id, SECOND);
        for (int id = 1; id <= 3; id++) run.leave(id, 11 * SECOND);
        for (int id = 1; id <= 3; id++) run.leave(id, 12 * SECOND);
        run.contribute(3, 34 * SECOND); // 离线期间的回调无效
        run.join(1, 35 * SECOND);
        run.join(3, 35 * SECOND);
        run.join(2, 35 * SECOND + 1);
        for (int id = 1; id <= 3; id++) run.join(id, 36 * SECOND);
        run.contribute(1, 55 * SECOND);
        run.contribute(2, 55 * SECOND);
        // 1 在线 10 + 26 秒，2 少 1 纳秒，3 后半程没有有效贡献。
        assertEquals(Set.of(1), run.close(FIELD, BODY, true, true, 61 * SECOND));
    }

    @Test
    void thirtySecondsRequiresBothHalvesAndMidpointBelongsToSecondHalf() {
        var run = new ArtisanRun("AKAYRUMBattle");
        for (int id = 1; id <= 3; id++) run.join(id, 0);
        run.contribute(1, 0);
        run.contribute(2, 15 * SECOND - 1);
        run.contribute(2, 15 * SECOND);
        run.contribute(3, 15 * SECOND);
        run.contribute(3, 29 * SECOND);
        assertEquals(Set.of(2), run.close(FIELD, BODY, true, true, 30 * SECOND));

        var shortRun = new ArtisanRun("AKAYRUMBattle");
        shortRun.join(1, 0);
        shortRun.contribute(1, 0);
        assertEquals(Set.of(1), shortRun.close(FIELD, BODY, true, true, 30 * SECOND - 1));
    }

    @Test
    void delayedCallbackCannotReopenAClosedRunEvenWhenNobodyQualified() {
        var run = new ArtisanRun("AKAYRUMBattle");
        run.join(1, 0);
        run.contribute(1, 0);
        assertTrue(run.close(FIELD, BODY, true, true, 30 * SECOND).isEmpty());
        run.contribute(1, 31 * SECOND);
        assertTrue(run.close(FIELD, BODY, true, true, 32 * SECOND).isEmpty());
    }

    private static Character member(int id) {
        Character chr = mock(Character.class);
        when(chr.getId()).thenReturn(id);
        return chr;
    }

    @ParameterizedTest
    @CsvSource({
            "PIERREBattle, 105200211, 8900100, 8900101, 8900103",
            "PIERREBattle, 105200211, 8900100, 8900102, 8900103",
            "CQBattle,     105200311, 8920100, 8920101, 8920106",
            "CQBattle,     105200311, 8920100, 8920102, 8920106",
            "CQBattle,     105200311, 8920100, 8920103, 8920106"
    })
    void transformedHitsCountButReplacementsAndChestsNeverClear(
            String script, int field, int body, int form, int chest) {
        var run = new ArtisanRun(script);
        var first = member(1);
        var second = member(2);
        var invalid = member(3);
        for (int id = 1; id <= 3; id++) run.enter(id);
        run.hit(first, field, body, 1);
        assertTrue(run.close(field, body, false, false, System.nanoTime()).isEmpty());
        run.hit(second, field, form, 1);
        run.hit(invalid, field, chest, 100);
        run.hit(invalid, field, body == 8900100 ? 8920101 : 8900101, 100);
        run.hit(invalid, field + 1, body, 1);
        run.hit(invalid, field, body, 0);
        run.hit(invalid, field, body, -1);
        run.hit(null, field, body, 1);
        assertTrue(run.close(field, form, true, true, System.nanoTime()).isEmpty());
        assertTrue(run.close(field, chest, true, true, System.nanoTime()).isEmpty());
        assertEquals(Set.of(1, 2), run.close(field, body, true, true, System.nanoTime()));
    }

    @Test
    void supportCountsOnlyForPresentMembersOfAnOngoingFightOnTheRightMap() {
        var run = new ArtisanRun("AKAYRUMBattle");
        var attacker = member(1);
        run.enter(2);
        run.support(2, FIELD); // 治疗不能开战或锁名单
        for (int id : new int[]{1, 3, 4, 5}) run.enter(id);
        run.hit(attacker, FIELD, BODY, 1);
        run.support(3, FIELD);
        run.support(4, FIELD + 1);
        run.exit(5);
        run.support(5, FIELD);
        run.enter(5);
        run.enter(6);
        run.support(6, FIELD);
        assertEquals(Set.of(1, 3), run.close(FIELD, BODY, true, true, System.nanoTime()));
    }

    @Test
    void settlementChecksLiveMembershipAndMapIdentityAndPassesTheWholeEligibleTeamOnce() {
        var event = mock(EventInstanceManager.class);
        var otherEvent = mock(EventInstanceManager.class);
        var map = mock(MapleMap.class);
        var otherMap = mock(MapleMap.class);
        var mob = mock(Monster.class);
        when(map.getId()).thenReturn(FIELD);
        when(otherMap.getId()).thenReturn(FIELD);
        when(map.getEventInstance()).thenReturn(event);
        when(mob.getId()).thenReturn(BODY);
        when(mob.getMap()).thenReturn(map);
        var team = List.of(member(1), member(2), member(3), member(4), member(5));
        when(event.getPlayers()).thenReturn(team);
        var run = new ArtisanRun("AKAYRUMBattle");
        for (Character chr : team) {
            int id = chr.getId();
            when(chr.isLoggedInWorld()).thenReturn(id != 3);
            when(chr.getEventInstance()).thenReturn(id == 4 ? otherEvent : event);
            when(chr.getMap()).thenReturn(id == 5 ? otherMap : map);
            run.enter(id);
        }
        try (var workshop = mockStatic(ArtisanWorkshop.class)) {
            for (Character chr : team) run.hit(chr, FIELD, BODY, 1);
            run.settle(event, mob, false, true);
            run.settle(event, mob, true, false);
            when(event.isEventDisposed()).thenReturn(true);
            run.settle(event, mob, true, true);
            workshop.verifyNoInteractions();
            when(event.isEventDisposed()).thenReturn(false);
            when(event.isEventCleared()).thenReturn(true);
            run.settle(event, mob, true, true);
            run.settle(event, mob, true, true);
            var expected=List.of(new ArtisanWorkshop.Winner(team.get(0),false),
                    new ArtisanWorkshop.Winner(team.get(1),false));
            workshop.verify(() -> ArtisanWorkshop.clearTeam(eq(expected),eq(Hunt.H04),any(Instant.class)));
            workshop.verifyNoMoreInteractions();
        }
    }
}
