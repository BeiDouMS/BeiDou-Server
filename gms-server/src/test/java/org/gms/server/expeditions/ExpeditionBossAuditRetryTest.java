package org.gms.server.expeditions;

import org.gms.server.expeditions.ExpeditionBossAuditStore.AuditRow;
import org.gms.service.persistence.ExpeditionBossAuditDataService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ExpeditionBossAuditRetryTest {
    @TempDir Path pending;

    static AuditRow sample(int channel) {
        return new AuditRow(0, channel, "HORNTAIL", 8810018, "暗黑龙王", 21, "队长",
                1798200000999L, 1798200085123L, 84124L, 2, 2, 22, "队员",
                null, null, 0L, 9381000111L, "[{\"cid\":22,\"damage\":9381000111}]");
    }

    private List<Path> records() throws IOException {
        try (var entries = Files.list(pending)) {
            return entries.filter(file -> file.toString().endsWith(".json")).toList();
        }
    }

    @Test void durableBeforeFirstAttemptAndRecoverableAfterRecreation() throws Exception {
        var row = sample(1);
        var failed = new ExpeditionBossAuditRetry(pending, current -> {
            assertEquals(1, assertDoesNotThrow(this::records).size());
            throw new IllegalStateException();
        });
        assertThrows(IllegalStateException.class, () -> failed.save(row));
        assertThrows(IllegalStateException.class, () -> failed.save(row));
        assertEquals(1, records().size());
        failed.replay(Long.MAX_VALUE);
        assertEquals(1, records().size());
        var recovered = new ArrayList<AuditRow>();
        var restarted = new ExpeditionBossAuditRetry(pending, recovered::add);
        restarted.replay(Long.MAX_VALUE);
        restarted.replay(Long.MAX_VALUE);
        assertEquals(List.of(row), recovered);
        assertTrue(records().isEmpty());
    }

    @Test void corruptedFileIsIsolatedAndDuplicateReceiptIsRemoved() throws Exception {
        var failed = new ExpeditionBossAuditRetry(pending, row -> { throw new IllegalStateException(); });
        assertThrows(IllegalStateException.class, () -> failed.save(sample(2)));
        Files.writeString(records().getFirst(), "{}");
        assertThrows(IllegalStateException.class, () -> failed.save(sample(3)));
        var calls = new AtomicInteger();
        new ExpeditionBossAuditRetry(pending, row -> {
            assertEquals(sample(3), row);
            calls.incrementAndGet();
            return false;
        }).replay(Long.MAX_VALUE);
        assertEquals(1, calls.get());
        assertTrue(records().isEmpty());
        try (var files = Files.list(pending)) {
            assertTrue(files.anyMatch(path -> path.toString().contains(".bad-")));
        }
    }

    @Test void diskFailureDoesNotSkipAvailableDatabase() throws Exception {
        var file = Files.writeString(pending.resolve("blocked"), "blocked");
        assertTrue(new ExpeditionBossAuditRetry(file, row -> true).save(sample(4)));
        assertEquals("blocked", Files.readString(file));
    }

    @Test void databaseAndPortAreIsolatedButAccountsAndChannelsShareTheSameDestination() throws Exception {
        var a = ExpeditionBossAuditRetry.destination(pending, "jdbc:mysql://localhost/realm?serverTimezone=UTC");
        var b = ExpeditionBossAuditRetry.destination(pending, "jdbc:mysql://localhost/second");
        assertNotNull(a);
        assertNotEquals(a, b);
        assertNotEquals(a, ExpeditionBossAuditRetry.destination(pending, "jdbc:mysql://localhost:3344/realm"));
        assertNotEquals(a, ExpeditionBossAuditRetry.destination(pending, "jdbc:mysql://other/realm"));
        var same = ExpeditionBossAuditRetry.destination(pending, "jdbc:mysql://user@LOCALHOST:3306/realm?useSSL=true");
        assertEquals(a, same);
        assertTrue(a.getFileName().toString().matches("[0-9a-f-]{36}"));
        assertNull(ExpeditionBossAuditRetry.destination(pending, null));
        assertNull(ExpeditionBossAuditRetry.destination(pending, "jdbc:mysql://localhost/"));
        var failed = new ExpeditionBossAuditRetry(a, row -> { throw new IllegalStateException(); });
        assertThrows(IllegalStateException.class, () -> failed.save(sample(1)));
        assertThrows(IllegalStateException.class, () -> failed.save(sample(2)));
        var recovered = new ArrayList<AuditRow>();
        new ExpeditionBossAuditRetry(b, recovered::add).replay(Long.MAX_VALUE);
        new ExpeditionBossAuditRetry(null, recovered::add).replay(Long.MAX_VALUE);
        assertTrue(recovered.isEmpty());
        new ExpeditionBossAuditRetry(same, recovered::add).replay(Long.MAX_VALUE);
        assertEquals(2, recovered.size());
        assertTrue(recovered.containsAll(List.of(sample(1), sample(2))));
    }

    @Test void cannotWriteWithoutLockOrRecycleConnectionWithUnconfirmedLock() throws Exception {
        var service = mock(ExpeditionBossAuditDataService.class);
        var con = mock(Connection.class);
        when(service.connection()).thenReturn(con);
        when(service.acquireAuditLock(anyString())).thenReturn(null, 0).thenThrow(new SQLException());
        for (int i = 0; i < 3; i++) {
            assertThrows(SQLException.class, () -> ExpeditionBossAuditStore.writeOnce(service, sample(1)));
        }
        verify(service, never()).releaseAuditLock(anyString());
        verify(con, never()).commit();
        verify(con).abort(any());
    }

    @Test void rollbackPrecedesUnlockAndFailedUnlockDiscardsSession() throws Exception {
        var service = mock(ExpeditionBossAuditDataService.class);
        var con = mock(Connection.class);
        when(service.connection()).thenReturn(con);
        when(service.acquireAuditLock(anyString())).thenReturn(1);
        when(service.releaseAuditLock(anyString())).thenReturn(0);
        // 默认影响行数为 0，不能当作已写入。
        var failure = assertThrows(SQLException.class, () -> ExpeditionBossAuditStore.writeOnce(service, sample(1)));
        var order = inOrder(con, service);
        order.verify(con).rollback();
        order.verify(service).releaseAuditLock(anyString());
        order.verify(con).abort(any());
        verify(con, never()).commit();
        assertEquals(1, failure.getSuppressed().length);
    }
}
