package org.gms.service;

import org.apache.ibatis.session.Configuration;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.entity.CharacterSaveData;
import org.gms.dao.entity.CharacterSaveRows;
import org.gms.dao.mapper.CharacterSaveMapper;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CharacterDataStoreTest {
    private final CharacterSaveMapper mapper = mock(CharacterSaveMapper.class);

    @Test void cooldownDeadlockRetryIsBoundedAndCannotReplayOtherFailures() throws Exception {
        var snapshot = List.of(new CharacterSaveRows.Cooldown(1141500, 900, 360000));
        for (int code : List.of(1213, 1205, 1062)) {
            var con = mock(Connection.class);
            var failure = new SQLException("write failed", code == 1213 ? "40001" : "HY000", code);
            when(con.prepareStatement(anyString())).thenThrow(failure);
            assertSame(failure, assertThrows(SQLException.class,
                    () -> CharacterDataStore.effects(con, 3, snapshot, List.of())));
            verify(con, times(code == 1213 ? 3 : 1)).prepareStatement(anyString());
            verify(con, never()).commit();
            verify(con, never()).close();
        }
        var auto = mock(Connection.class);
        when(auto.getAutoCommit()).thenReturn(true);
        when(auto.prepareStatement(anyString())).thenThrow(new SQLException("deadlock", "40001", 1213));
        assertThrows(SQLException.class, () -> CharacterDataStore.effects(auto, 3, snapshot, List.of()));
        verify(auto).prepareStatement(anyString());
    }

    @Test void rollbackFailureOnErrorNeverEnablesImplicitCommit() throws Exception {
        var con = mock(Connection.class);
        when(con.getAutoCommit()).thenReturn(true);
        when(con.getTransactionIsolation()).thenReturn(Connection.TRANSACTION_REPEATABLE_READ);
        doThrow(new SQLException()).when(con).rollback();
        var failure = assertThrows(AssertionError.class, () -> {
            try (var ignored = new CharacterDataStore.SaveTransaction(con)) {
                throw new AssertionError();
            }
        });
        assertEquals(1, failure.getSuppressed().length);
        verify(con).rollback();
        verify(con, never()).setAutoCommit(true);
        verify(con, never()).setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
        verify(con, never()).commit();
    }

    @Test void successfulCommitRestoresIsolationAndDoesNotRollbackPostCommitFailure() throws Exception {
        var con = mock(Connection.class);
        when(con.getAutoCommit()).thenReturn(true);
        when(con.getTransactionIsolation()).thenReturn(Connection.TRANSACTION_READ_COMMITTED);
        assertThrows(IllegalStateException.class, () -> {
            try (var transaction = new CharacterDataStore.SaveTransaction(con)) {
                transaction.commit();
                throw new IllegalStateException();
            }
        });
        var order = inOrder(con);
        order.verify(con).commit();
        order.verify(con).setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
        order.verify(con).setAutoCommit(true);
        verify(con, never()).rollback();
    }

    private static CharacterSaveRows.Quest quest(int id) {
        return new CharacterSaveRows.Quest(id, 1, 10, 0, 0, 1, Map.of(id, "001"), List.of(id));
    }

    @Test void namedStatementsBindTheFullCharacterSnapshotAndChildren() throws Exception {
        var config = new Configuration();
        config.addMapper(CharacterSaveMapper.class);
        var sample = new CharacterSaveData();
        sample.setIntelligence(41);
        sample.setLastExpGainTime(new Timestamp(1000));
        sample.setLimitBreak(3100000000L);
        sample.setId(42);
        for (var method : CharacterSaveMapper.class.getDeclaredMethods()) {
            String name = method.getName();
            var mapped = config.getMappedStatement(CharacterSaveMapper.class.getName() + "." + name);
            var params = new HashMap<String, Object>();
            params.put("row", sample);
            params.put("id", 42);
            params.put("rows", List.of(quest(100)));
            if (name.equals("insertCharacter") || name.equals("updateCharacter")) {
                var sql = mapped.getBoundSql(params);
                assertEquals(name.equals("insertCharacter") ? 23 : 57, sql.getParameterMappings().size());
                var ps = mock(PreparedStatement.class);
                config.newParameterHandler(mapped, params, sql).setParameters(ps);
                if (name.equals("updateCharacter")) {
                    verify(ps).setInt(6, 41);
                    verify(ps).setLong(56, 3100000000L);
                    verify(ps).setInt(57, 42);
                } else {
                    assertArrayEquals(new String[]{"row.id"}, mapped.getKeyProperties());
                }
            }
            if (name.equals("insertQuests")) assertArrayEquals(new String[]{"rows.statusId"}, mapped.getKeyProperties());
            if (name.equals("deleteBuddies")) assertTrue(mapped.getBoundSql(params).getSql().contains("pending = 0"));
        }
    }

    @Test void questKeysAreBoundAcrossBatchesWithoutAssumingContiguousIds() {
        var quests = new ArrayList<CharacterSaveRows.Quest>();
        for (int i = 1; i <= 129; i++) quests.add(quest(i));
        var keys = new AtomicLong(3000000000L);
        when(mapper.insertQuests(eq(41), anyList())).thenAnswer(call -> {
            List<CharacterSaveRows.Quest> batch = call.getArgument(1);
            batch.forEach(q -> q.setStatusId(keys.addAndGet(3)));
            return batch.size();
        });
        when(mapper.insertProgress(eq(41), anyList())).thenAnswer(call -> {
            List<CharacterSaveRows.Progress> rows = call.getArgument(1);
            for (var row : rows) assertEquals(3000000000L + 3L * row.progressId(), row.statusId());
            return rows.size();
        });
        when(mapper.insertMedals(eq(41), anyList())).thenAnswer(call -> {
            List<CharacterSaveRows.Medal> rows = call.getArgument(1);
            for (var row : rows) assertEquals(3000000000L + 3L * row.mapId(), row.statusId());
            return rows.size();
        });
        CharacterDataStore.replaceQuests(mapper, 41, quests);
        var order = inOrder(mapper);
        order.verify(mapper).deleteMedals(41);
        order.verify(mapper).deleteProgress(41);
        order.verify(mapper).deleteQuests(41);
        verify(mapper, times(2)).insertQuests(eq(41), anyList());
        verify(mapper, times(2)).insertProgress(eq(41), anyList());
        verify(mapper, times(2)).insertMedals(eq(41), anyList());
    }

    @Test void missingGeneratedKeysStopAllDependentWrites() {
        var rows = List.of(quest(1), quest(2));
        rows.getLast().setStatusId(99);
        when(mapper.insertQuests(41, rows)).thenAnswer(call -> {
            rows.getFirst().setStatusId(12);
            return 2;
        });
        assertThrows(IllegalStateException.class, () -> CharacterDataStore.replaceQuests(mapper, 41, rows));
        verify(mapper, never()).insertProgress(anyInt(), anyList());
        verify(mapper, never()).insertMedals(anyInt(), anyList());
    }

    private static Connection connection() throws SQLException {
        var con = mock(Connection.class);
        when(con.getAutoCommit()).thenReturn(true);
        when(con.getTransactionIsolation()).thenReturn(Connection.TRANSACTION_REPEATABLE_READ);
        return con;
    }

    private void route(MockedStatic<BorrowedMapper> bridge) {
        bridge.when(() -> BorrowedMapper.call(any(Connection.class), eq(CharacterSaveMapper.class), any()))
                .thenAnswer(call -> {
                    Function<CharacterSaveMapper, Object> operation = call.getArgument(2);
                    return operation.apply(mapper);
                });
    }

    private static void empty(CharacterDataStore.SaveTransaction tx, CharacterDataStore.Checkpoint checkpoint,
                              int id, boolean incremental) throws SQLException {
        var detail = tx.details(checkpoint, id, incremental);
        detail.actions(List.of(), List.of());
        detail.skills(List.of());
        detail.details(List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
    }

    @Test void firstManualPeriodicAndChangedOwnerAllForceFullWrite() throws Exception {
        var con = connection();
        var checkpoint = new CharacterDataStore.Checkpoint();
        try (var bridge = mockStatic(BorrowedMapper.class)) {
            route(bridge);
            for (int n = 0; n < 10; n++) {
                assertEquals(n == 0, checkpoint.nextIsFull(41));
                assertTrue(checkpoint.nextIsFull(42));
                try (var tx = new CharacterDataStore.SaveTransaction(con)) {
                    empty(tx, checkpoint, 41, true);
                    tx.commit();
                }
            }
            assertEquals(new CharacterDataStore.SaveStats(1, 9, 17, 63), checkpoint.stats());
            verify(mapper).deleteKeys(41);
            verify(mapper).deleteQuests(41);
            verify(mapper, times(10)).deleteBuddies(41);
            assertTrue(checkpoint.nextIsFull(41));
            for (int n = 0; n < 3; n++) {
                try (var tx = new CharacterDataStore.SaveTransaction(con)) {
                    empty(tx, checkpoint, n == 2 ? 42 : 41, n != 1);
                    tx.commit();
                }
            }
            assertEquals(new CharacterDataStore.SaveStats(4, 9, 41, 63), checkpoint.stats());
            verify(mapper, times(3)).deleteKeys(41);
            verify(mapper).deleteKeys(42);
        }
    }

    @Test void explicitSaveResetsThePeriodicBudgetAndRollbackDoesNotAdvanceIt() throws Exception {
        var con = connection();
        var checkpoint = new CharacterDataStore.Checkpoint();
        try (var bridge = mockStatic(BorrowedMapper.class)) {
            route(bridge);
            for (int n = 0; n < 16; n++) {
                try (var tx = new CharacterDataStore.SaveTransaction(con)) {
                    empty(tx, checkpoint, 41, n != 6);
                    tx.commit();
                }
                assertEquals(n == 15, checkpoint.nextIsFull(41));
            }
            try (var tx = new CharacterDataStore.SaveTransaction(con)) {
                empty(tx, checkpoint, 41, false);
            }
            assertTrue(checkpoint.nextIsFull(41));
        }
    }

    @Test void containerCostHintFollowsOnlyCommittedExplicitSavesWithoutChangingTheFullCycle() throws Exception {
        var con = connection();
        var checkpoint = new CharacterDataStore.Checkpoint();
        try (var bridge = mockStatic(BorrowedMapper.class)) {
            route(bridge);
            assertFalse(checkpoint.needsContainerBaseline(41));
            try (var tx = new CharacterDataStore.SaveTransaction(con)) {
                empty(tx, checkpoint, 41, false);
                assertFalse(checkpoint.needsContainerBaseline(41));
                tx.commit();
            }
            assertFalse(checkpoint.nextIsFull(41));
            assertTrue(checkpoint.needsContainerBaseline(41));
            assertFalse(checkpoint.needsContainerBaseline(42));
            try (var tx = new CharacterDataStore.SaveTransaction(con)) {
                empty(tx, checkpoint, 41, true);
            }
            assertTrue(checkpoint.needsContainerBaseline(41));
            for (int i = 1; i <= 10; i++) {
                assertEquals(i == 10, checkpoint.nextIsFull(41));
                try (var tx = new CharacterDataStore.SaveTransaction(con)) {
                    empty(tx, checkpoint, 41, true);
                    tx.commit();
                }
                assertFalse(checkpoint.needsContainerBaseline(41));
            }
            assertEquals(2, checkpoint.stats().full());
            assertEquals(9, checkpoint.stats().incremental());
        }
    }

    @Test void partialOverlapOrUnknownCommitCannotInstallAnUnconfirmedBaseline() throws Exception {
        var con = connection();
        var checkpoint = new CharacterDataStore.Checkpoint();
        try (var bridge = mockStatic(BorrowedMapper.class)) {
            route(bridge);
            try (var tx = new CharacterDataStore.SaveTransaction(con);
                 var other = new CharacterDataStore.SaveTransaction(connection())) {
                tx.details(checkpoint, 41, true).actions(List.of(), List.of());
                assertThrows(IllegalStateException.class, tx::commit);
                assertThrows(IllegalStateException.class, () -> other.details(checkpoint, 41, true));
            }
            verify(con, never()).commit();
            try (var tx = new CharacterDataStore.SaveTransaction(con)) {
                empty(tx, checkpoint, 41, true);
                tx.commit();
            }
            var stats = checkpoint.stats();
            assertEquals(1, stats.full());
            doThrow(new SQLException()).doNothing().when(con).commit();
            try (var tx = new CharacterDataStore.SaveTransaction(con)) {
                empty(tx, checkpoint, 41, true);
                assertThrows(SQLException.class, tx::commit);
            }
            assertEquals(stats, checkpoint.stats());
            assertTrue(checkpoint.nextIsFull(41));
            try (var tx = new CharacterDataStore.SaveTransaction(con)) {
                empty(tx, checkpoint, 41, true);
                tx.commit();
            }
            assertEquals(2, checkpoint.stats().full());
            assertEquals(0, checkpoint.stats().incremental());
        }
    }
}
