package org.gms.server.expeditions;

import org.gms.client.Character;
import org.gms.config.GameConfig;
import org.gms.server.expeditions.ExpeditionBossLog.BossLogEntry;
import org.gms.server.maps.MapleMap;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 仅使用模拟 JDBC，不启动数据库或服务进程。 */
class ExpeditionBattleAdmissionTest {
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
        var add = mock(PreparedStatement.class);
        when(db.prepareStatement(startsWith("INSERT"))).thenReturn(add);
        when(add.executeUpdate()).thenReturn(1);
        assertFalse(ExpeditionBossLog.chargeParty(db, BossLogEntry.VONBON, List.of(1, 2), 0, () -> false));
        verify(add, times(2)).executeUpdate();
        verify(db).rollback();
        verify(db, never()).commit();
    }

    @Test
    void wholeTeamChargedOnceAndCommittedOnlyAfterAllChecks() throws SQLException {
        var db = mock(Connection.class);
        var query = mock(PreparedStatement.class);
        var add = mock(PreparedStatement.class);
        var rows = mock(ResultSet.class);
        when(db.prepareStatement(startsWith("SELECT"))).thenReturn(query);
        when(db.prepareStatement(startsWith("INSERT"))).thenReturn(add);
        when(query.executeQuery()).thenReturn(rows);
        when(rows.next()).thenReturn(true);
        when(rows.getInt(1)).thenReturn(0, 1);
        when(add.executeUpdate()).thenReturn(1);
        assertTrue(ExpeditionBossLog.chargeParty(db, BossLogEntry.CQ, List.of(1, 2), 2, () -> true));
        var order = inOrder(db, query, add);
        order.verify(db).setAutoCommit(false);
        order.verify(query).setString(2, "CQ");
        order.verify(query).setTimestamp(eq(3), any(Timestamp.class));
        order.verify(query, times(2)).executeQuery();
        order.verify(add).setString(2, "CQ");
        order.verify(add).setInt(1, 1);
        order.verify(add).executeUpdate();
        order.verify(add).setInt(1, 2);
        order.verify(add).executeUpdate();
        order.verify(db).commit();
        verify(db, never()).rollback();
    }

    @Test
    void exhaustedMemberStopsTeamBeforeAnyInsert() throws SQLException {
        var db = mock(Connection.class);
        var query = mock(PreparedStatement.class);
        var rows = mock(ResultSet.class);
        when(db.prepareStatement(startsWith("SELECT"))).thenReturn(query);
        when(query.executeQuery()).thenReturn(rows);
        when(rows.next()).thenReturn(true);
        when(rows.getInt(1)).thenReturn(0, 2);
        assertFalse(ExpeditionBossLog.chargeParty(db, BossLogEntry.AKAYRUM, List.of(1, 2), 2, () -> fail("quota exhausted")));
        verify(db, never()).prepareStatement(startsWith("INSERT"));
        verify(db).rollback();
        verify(db, never()).commit();
    }

    @Test
    void unlimitedStillLogsAndFailedSecondInsertRollsBackAll() throws SQLException {
        var db = mock(Connection.class);
        var add = mock(PreparedStatement.class);
        when(db.prepareStatement(startsWith("INSERT"))).thenReturn(add);
        when(add.executeUpdate()).thenReturn(1).thenThrow(new SQLException("test"));
        assertThrows(SQLException.class,
                () -> ExpeditionBossLog.chargeParty(db, BossLogEntry.VELLUM, List.of(1, 2), 0, () -> true));
        verify(db, never()).prepareStatement(startsWith("SELECT"));
        verify(db).rollback();
        verify(db, never()).commit();
    }
}
