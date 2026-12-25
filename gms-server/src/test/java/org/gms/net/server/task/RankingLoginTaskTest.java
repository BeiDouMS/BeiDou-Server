package org.gms.net.server.task;

import org.apache.ibatis.executor.result.DefaultResultContext;
import org.apache.ibatis.session.ResultHandler;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.RankingLoginMapper;
import org.gms.dao.mapper.RankingLoginMapper.Change;
import org.gms.dao.mapper.RankingLoginMapper.Row;
import org.gms.service.persistence.RankingLoginService;
import org.junit.jupiter.api.Test;

import java.sql.*;
import java.util.List;
import java.util.function.Function;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RankingLoginTaskTest {
    private final RankingLoginMapper mapper = mock(RankingLoginMapper.class);
    private final Connection con = mock(Connection.class);

    private void world(int id, List<Row> rows) {
        doAnswer(call -> {
            ResultHandler<Row> handler = call.getArgument(1);
            var context = new DefaultResultContext<Row>();
            for (var row : rows) {
                context.nextResultObject(row);
                handler.handleResult(context);
            }
            return null;
        }).when(mapper).world(eq(id), any());
    }

    @Test void worldOrderGivesIndependentJobRanksAndRespectsLastLogin() throws Exception {
        world(0, List.of(
                new Row(31, 1, 6, 5, 3, 8, null, 0),
                new Row(32, 2, 6, 5, 3, 8, new Timestamp(300), 0),
                new Row(33, 1, 6, 5, 3, 8, new Timestamp(400), 2),
                new Row(34, 25, 6, 5, 3, 8, new Timestamp(10), 0),
                new Row(35, null, 6, 5, 3, 8, null, 0)));
        new RankingLoginService(mapper).refresh(1, 22, 200, false);
        var order = inOrder(mapper);
        order.verify(mapper).world(eq(0), any());
        order.verify(mapper).update(new Change(31, 0, 1, 10, true, 1, 10));
        order.verify(mapper).update(new Change(32, 0, 2, 4, true, 1, 2));
        order.verify(mapper).update(new Change(33, 0, 3, 8, true, 2, 9));
        order.verify(mapper).update(new Change(34, 0, 4, 7, false, 0, 11));
        order.verify(mapper).update(new Change(35, 0, 5, 6, false, 0, 11));
        verifyNoMoreInteractions(mapper);
    }

    @Test void lateFailureRollsBackResetAndAllBatchesAcrossWorlds() throws Exception {
        world(0, IntStream.rangeClosed(1, 257).mapToObj(id -> new Row(id, 1, 0, 0, 0, 0, null, 0)).toList());
        world(1, List.of(new Row(258, 1, 0, 0, 0, 0, null, 0)));
        var update = mock(PreparedStatement.class);
        when(con.getAutoCommit()).thenReturn(true);
        when(con.prepareStatement(anyString())).thenReturn(update);
        when(update.executeBatch()).thenReturn(new int[256], new int[]{Statement.SUCCESS_NO_INFO},
                new int[]{Statement.EXECUTE_FAILED});
        // 替换读端，写端保留完整 MyBatis BATCH 与 JDBC 计数校验。
        try (var borrowed = mockStatic(BorrowedMapper.class, call -> {
            if (!"call".equals(call.getMethod().getName())) return call.callRealMethod();
            Function<RankingLoginMapper, ?> operation = call.getArgument(2);
            return operation.apply(mapper);
        })) {
            assertThrows(SQLException.class, () -> RankingLoginTask.refresh(con, 2, 22, 100, true));
        }
        var order = inOrder(con, mapper, update);
        order.verify(con).setAutoCommit(false);
        order.verify(mapper).reset();
        order.verify(mapper).world(eq(0), any());
        order.verify(update, calls(2)).executeBatch();
        order.verify(mapper).world(eq(1), any());
        order.verify(update).executeBatch();
        order.verify(con).rollback();
        order.verify(con).setAutoCommit(true);
        verify(update, times(258)).addBatch();
        verify(con, never()).commit();
    }

    @Test void unchangedRanksNeedNoWriteAndRollbackFailureNeverEnablesImplicitCommit() throws Exception {
        world(0, List.of(new Row(31, 1, 1, 0, 1, 0, null, 0)));
        new RankingLoginService(mapper).refresh(1, 22, 100, false);
        verify(mapper, never()).update(any());
        when(con.getAutoCommit()).thenReturn(true);
        when(con.prepareStatement(anyString())).thenThrow(new SQLException("query"));
        doThrow(new SQLException("rollback")).when(con).rollback();
        var error = assertThrows(SQLException.class, () -> RankingLoginTask.refresh(con, 1, 22, 100, false));
        assertEquals(1, error.getSuppressed().length);
        verify(con, never()).setAutoCommit(true);
        verify(con, never()).commit();
    }
}
