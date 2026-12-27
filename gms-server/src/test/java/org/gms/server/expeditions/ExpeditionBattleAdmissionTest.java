package org.gms.server.expeditions;

import org.gms.client.Character;
import org.gms.config.GameConfig;
import org.gms.dao.model.StoreRow;
import org.gms.server.expeditions.ExpeditionBossLog.BossLogEntry;
import org.gms.server.maps.MapleMap;
import org.gms.service.persistence.ExpeditionBossLogDataService;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 使用模拟数据服务和事务连接，不启动数据库或服务进程。 */
@org.junit.jupiter.api.extension.ExtendWith(org.gms.support.OfflineGameContext.class)
class ExpeditionBattleAdmissionTest {
    @Test
    void balrogRequiresSameLiveRosterWithoutRootAbyssQuest() {
        for (var type : List.of(ExpeditionType.BALROG_NORMAL, ExpeditionType.BALROG_EASY)) {
            boolean easy = type == ExpeditionType.BALROG_EASY;
            String name = easy ? "BalrogBattle_Easy" : "BalrogBattle";
            assertEquals(easy ? "BalrogEasy2" : "Balrog2", type.battleInstance(2));
            assertEquals(easy ? 105100400 : 105100300, type.getBattleMap());
            var team = mock(Expedition.class);
            var leader = mock(Character.class);
            var lobby = mock(MapleMap.class);
            var other = mock(MapleMap.class);
            when(lobby.getId()).thenReturn(105100100);
            when(other.getId()).thenReturn(105100100);
            when(team.getType()).thenReturn(type);
            when(team.getLeader()).thenReturn(leader);
            when(team.getRecruitingMap()).thenReturn(lobby);
            when(team.getMembers()).thenReturn(Map.of(2, "leader"));
            when(leader.getId()).thenReturn(2);
            when(leader.getLevel()).thenReturn(50);
            when(leader.isLoggedInWorld()).thenReturn(true);
            when(leader.isAlive()).thenReturn(true);
            when(leader.getMap()).thenReturn(lobby);
            try (var config = mockStatic(GameConfig.class)) {
                assertEquals(easy ? 3 : 6, type.getMinSize());
                assertFalse(ExpeditionBossLog.admitBattle(team, name, List.of(leader), () -> fail("short")));
                config.when(() -> GameConfig.getServerBoolean("use_enable_solo_expeditions")).thenReturn(true);
                assertTrue(ExpeditionBossLog.admitBattle(team, name, List.of(leader), () -> true));
                assertFalse(ExpeditionBossLog.admitBattle(team, "0_EXAMPLE", List.of(leader), () -> fail("fallback")));
                when(leader.getMap()).thenReturn(other);
                assertFalse(ExpeditionBossLog.admitBattle(team, name, List.of(leader), () -> fail("channel")));
                when(leader.getMap()).thenReturn(lobby);
                when(team.getMembers()).thenReturn(Map.of(2, "leader", 3, "offline"));
                assertFalse(ExpeditionBossLog.admitBattle(team, name, List.of(leader), () -> fail("offline")));
                verify(leader, never()).getQuestStatus(30027);
            }
        }
    }

    private static List<StoreRow> count(int attempts) {
        var row = new StoreRow();
        row.put("attempts", attempts);
        return List.of(row);
    }

    @Test
    void admissionRequiresRegisteredCharacterOnThisMapWithTaskAndRightScript() {
        var run = mock(Expedition.class);
        var member = mock(Character.class);
        var lobby = mock(MapleMap.class);
        when(lobby.getId()).thenReturn(105200600);
        when(member.getId()).thenReturn(42);
        when(member.getMap()).thenReturn(lobby);
        when(member.isAlive()).thenReturn(true);
        when(member.isLoggedInWorld()).thenReturn(true);
        when(member.getLevel()).thenReturn(125);
        when(run.getType()).thenReturn(ExpeditionType.PIERRE);
        when(run.getRecruitingMap()).thenReturn(lobby);
        when(run.getLeader()).thenReturn(member);
        when(run.getMembers()).thenReturn(Map.of(42, "leader"));
        try (var config = mockStatic(GameConfig.class)) {
            assertFalse(ExpeditionBossLog.admitBattle(run, "PIERREBattle", List.of(member), () -> true)); // 缺少其余五名成员
            config.when(() -> GameConfig.getServerBoolean("use_enable_solo_expeditions")).thenReturn(true);
            assertFalse(ExpeditionBossLog.admitBattle(run, "PIERREBattle", List.of(member), () -> true)); // 任务未开始
            when(member.getQuestStatus(30027)).thenReturn((byte) -1);
            assertFalse(ExpeditionBossLog.admitBattle(run, "PIERREBattle", List.of(member), () -> true));
            when(member.getQuestStatus(30027)).thenReturn((byte) 1);
            assertFalse(ExpeditionBossLog.admitBattle(run, "PIERREBattle", List.of(member), () -> false));
            assertTrue(ExpeditionBossLog.admitBattle(run, "PIERREBattle", List.of(member), () -> true));
            when(member.getQuestStatus(30027)).thenReturn((byte) 2);
            assertTrue(ExpeditionBossLog.admitBattle(run, "PIERREBattle", List.of(member), () -> true));
            assertFalse(ExpeditionBossLog.admitBattle(run, "0_EXAMPLE", List.of(member), () -> true));
            when(member.getLevel()).thenReturn(124);
            assertFalse(ExpeditionBossLog.admitBattle(run, "PIERREBattle", List.of(member), () -> true));
            when(member.getLevel()).thenReturn(125);
            var otherLobby = mock(MapleMap.class);
            when(member.getMap()).thenReturn(otherLobby);
            assertFalse(ExpeditionBossLog.admitBattle(run, "PIERREBattle", List.of(member), () -> true));
            when(member.getMap()).thenReturn(lobby);
            when(run.getMembers()).thenReturn(Map.of(42, "leader", 43, "offline"));
            assertFalse(ExpeditionBossLog.admitBattle(run, "PIERREBattle", List.of(member), () -> true));
        }
    }

    @Test
    void registrationFailureRollsBackEvenAfterSuccessfulQuotaChecks() throws SQLException {
        var db = mock(Connection.class);
        var store = mock(ExpeditionBossLogDataService.class);
        when(store.chargePartyInsertBosslogDaily(anyInt(), eq("VONBON"))).thenReturn(1);
        try (var source = mockStatic(ExpeditionBossLogDataService.class)) {
            source.when(() -> ExpeditionBossLogDataService.using(db)).thenReturn(store);
            assertFalse(ExpeditionBossLog.chargeParty(db, BossLogEntry.VONBON, List.of(1, 2), 0, () -> false));
            verify(store).chargePartyInsertBosslogDaily(1, "VONBON");
            verify(store).chargePartyInsertBosslogDaily(2, "VONBON");
            verifyNoMoreInteractions(store);
        }
        verify(db).rollback();
        verify(db, never()).commit();
    }

    @Test
    void wholeTeamChargedOnceAndCommittedOnlyAfterAllChecks() throws SQLException {
        var db = mock(Connection.class);
        var store = mock(ExpeditionBossLogDataService.class);
        when(store.chargePartySelectBosslogDaily(eq(1), eq("CQ"), any(Timestamp.class))).thenReturn(count(0));
        when(store.chargePartySelectBosslogDaily(eq(2), eq("CQ"), any(Timestamp.class))).thenReturn(count(1));
        when(store.chargePartyInsertBosslogDaily(anyInt(), eq("CQ"))).thenReturn(1);
        try (var source = mockStatic(ExpeditionBossLogDataService.class)) {
            source.when(() -> ExpeditionBossLogDataService.using(db)).thenReturn(store);
            assertTrue(ExpeditionBossLog.chargeParty(db, BossLogEntry.CQ, List.of(1, 2), 2, () -> true));
        }
        var order = inOrder(db, store);
        order.verify(db).setAutoCommit(false);
        order.verify(store).chargePartySelectBosslogDaily(eq(1), eq("CQ"), any(Timestamp.class));
        order.verify(store).chargePartySelectBosslogDaily(eq(2), eq("CQ"), any(Timestamp.class));
        order.verify(store).chargePartyInsertBosslogDaily(1, "CQ");
        order.verify(store).chargePartyInsertBosslogDaily(2, "CQ");
        order.verify(db).commit();
        verifyNoMoreInteractions(store);
        verify(db, never()).rollback();
    }

    @Test
    void exhaustedMemberStopsTeamBeforeAnyInsert() throws SQLException {
        var db = mock(Connection.class);
        var store = mock(ExpeditionBossLogDataService.class);
        when(store.chargePartySelectBosslogDaily(eq(1), eq("AKAYRUM"), any(Timestamp.class))).thenReturn(count(0));
        when(store.chargePartySelectBosslogDaily(eq(2), eq("AKAYRUM"), any(Timestamp.class))).thenReturn(count(2));
        try (var source = mockStatic(ExpeditionBossLogDataService.class)) {
            source.when(() -> ExpeditionBossLogDataService.using(db)).thenReturn(store);
            assertFalse(ExpeditionBossLog.chargeParty(db, BossLogEntry.AKAYRUM, List.of(1, 2), 2, () -> fail("quota exhausted")));
        }
        verify(store).chargePartySelectBosslogDaily(eq(1), eq("AKAYRUM"), any(Timestamp.class));
        verify(store).chargePartySelectBosslogDaily(eq(2), eq("AKAYRUM"), any(Timestamp.class));
        verifyNoMoreInteractions(store);
        verify(db).rollback();
        verify(db, never()).commit();
    }

    @Test
    void unlimitedStillLogsAndFailedSecondInsertRollsBackAll() throws SQLException {
        var db = mock(Connection.class);
        var store = mock(ExpeditionBossLogDataService.class);
        var failed = new SQLException("second insert");
        when(store.chargePartyInsertBosslogDaily(1, "VELLUM")).thenReturn(1);
        when(store.chargePartyInsertBosslogDaily(2, "VELLUM")).thenThrow(failed);
        try (var source = mockStatic(ExpeditionBossLogDataService.class)) {
            source.when(() -> ExpeditionBossLogDataService.using(db)).thenReturn(store);
            assertSame(failed, assertThrows(SQLException.class,
                    () -> ExpeditionBossLog.chargeParty(db, BossLogEntry.VELLUM, List.of(1, 2), 0, () -> fail("insert failed"))));
        }
        verify(store).chargePartyInsertBosslogDaily(1, "VELLUM");
        verify(store).chargePartyInsertBosslogDaily(2, "VELLUM");
        verifyNoMoreInteractions(store);
        verify(db).rollback();
        verify(db, never()).commit();
    }
}
