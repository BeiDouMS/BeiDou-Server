package org.gms.net.server.task;

import org.gms.dao.JdbcStatements;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RankingLoginTaskTest {
    private final Connection con = mock(Connection.class);
    private final PreparedStatement reset = mock(PreparedStatement.class);
    private final PreparedStatement select = mock(PreparedStatement.class);
    private final PreparedStatement update = mock(PreparedStatement.class);

    @BeforeEach void prepare() throws SQLException {
        when(con.getAutoCommit()).thenReturn(true);
        when(con.prepareStatement(JdbcStatements.sql(RankingLoginTask.class, "reset"))).thenReturn(reset);
        when(con.prepareStatement(JdbcStatements.sql(RankingLoginTask.class, "world"))).thenReturn(select);
        when(con.prepareStatement(JdbcStatements.sql(RankingLoginTask.class, "update"))).thenReturn(update);
    }

    @Test void worldOrderGivesIndependentJobRanksAndRespectsLastLogin() throws Exception {
        var rs = mock(ResultSet.class);
        when(select.executeQuery()).thenReturn(rs);
        when(rs.next()).thenReturn(true, true, true, true, false);
        when(rs.getInt("jobGroup")).thenReturn(1, 2, 1, 25);
        when(rs.getInt("id")).thenReturn(31, 32, 33, 34);
        when(rs.getTimestamp("lastlogin")).thenReturn(null, new Timestamp(300), new Timestamp(400), new Timestamp(10));
        when(rs.getInt("loggedin")).thenReturn(0, 2);
        when(rs.getInt("overallRank")).thenReturn(6);
        when(rs.getInt("jobRank")).thenReturn(3);
        when(rs.getInt("rankMove")).thenReturn(5);
        when(rs.getInt("jobRankMove")).thenReturn(8);
        when(update.executeBatch()).thenReturn(new int[]{1, 1, 1, 1});
        RankingLoginTask.refresh(con, 1, 22, 200, false);
        var order = inOrder(update);
        for (int[] row : new int[][]{{1, 10, 1, 10, 31}, {2, 4, 1, 2, 32}, {3, 8, 2, 9, 33}, {4, 7, 0, 11, 34}}) {
            order.verify(update).setInt(1, row[0]);
            order.verify(update).setInt(2, row[1]);
            order.verify(update).setBoolean(3, row[2] != 0);
            order.verify(update).setInt(4, row[2]);
            order.verify(update).setBoolean(5, row[2] != 0);
            order.verify(update).setInt(6, row[3]);
            order.verify(update).setInt(7, row[4]);
            order.verify(update).setInt(8, 0);
            order.verify(update).addBatch();
        }
        verify(select).executeQuery();
        verify(update).executeBatch();
        verify(update, never()).executeUpdate();
        verifyNoInteractions(reset);
        verify(con).commit();
    }

    @Test void lateFailureRollsBackResetAndAllBatchesAcrossWorlds() throws Exception {
        var first = mock(ResultSet.class);
        var second = mock(ResultSet.class);
        var count = new AtomicInteger();
        when(first.next()).thenAnswer(call -> count.incrementAndGet() <= 257);
        when(second.next()).thenReturn(true, false);
        when(select.executeQuery()).thenReturn(first, second);
        when(update.executeBatch()).thenReturn(new int[256], new int[]{Statement.SUCCESS_NO_INFO},
                new int[]{Statement.EXECUTE_FAILED});
        assertThrows(SQLException.class, () -> RankingLoginTask.refresh(con, 2, 22, 100, true));
        var order = inOrder(con, reset, select, update);
        order.verify(con).setAutoCommit(false);
        order.verify(reset).executeUpdate();
        order.verify(select).setInt(1, 0);
        order.verify(update).executeBatch();
        order.verify(update).executeBatch();
        order.verify(select).setInt(1, 1);
        order.verify(update).executeBatch();
        order.verify(con).rollback();
        order.verify(con).setAutoCommit(true);
        verify(con, never()).commit();
    }

    @Test void unchangedRanksNeedNoWriteAndRollbackFailureNeverEnablesImplicitCommit() throws Exception {
        var rs = mock(ResultSet.class);
        when(select.executeQuery()).thenReturn(rs);
        when(rs.next()).thenReturn(true, false);
        when(rs.getInt("overallRank")).thenReturn(1);
        when(rs.getInt("jobRank")).thenReturn(1);
        RankingLoginTask.refresh(con, 1, 22, 100, false);
        verify(update, never()).executeBatch();
        verify(con).commit();
        doThrow(new SQLException()).when(con).rollback();
        when(select.executeQuery()).thenThrow(new SQLException());
        var error = assertThrows(SQLException.class, () -> RankingLoginTask.refresh(con, 1, 22, 100, false));
        assertEquals(1, error.getSuppressed().length);
        verify(con, times(1)).setAutoCommit(true);
    }
}
