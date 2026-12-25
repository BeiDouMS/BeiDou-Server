package org.gms.server;

import org.gms.client.Character;
import org.gms.client.inventory.ItemFactory;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.mapper.ItemStoreMapper;
import org.gms.dao.mapper.PlayerTradeMapper;
import org.gms.server.TradePersistence.Outcome;
import org.gms.server.TradePersistence.Snapshot;
import org.gms.service.ItemContainerVersion;
import org.gms.support.OfflineGameContext;
import org.gms.util.DatabaseConnection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedStatic;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** 模拟 JDBC 故障，容器版本和真实 ItemFactory 保存流程保留。 */
@ExtendWith(OfflineGameContext.class)
class TradePersistenceTest {
    private static class Tx implements AutoCloseable {
        final Connection connection = mock(Connection.class);
        final PlayerTradeMapper trades = mock(PlayerTradeMapper.class);
        final ItemStoreMapper items = mock(ItemStoreMapper.class);
        final Storage storage = mock(Storage.class);
        final ItemContainerVersion a = new ItemContainerVersion(), b = new ItemContainerVersion();
        final Snapshot first, second;
        final MockedStatic<BorrowedMapper> mappers = mockStatic(BorrowedMapper.class);

        @SuppressWarnings("unchecked")
        Tx() throws Exception {
            a.loaded(ItemFactory.INVENTORY, 1, 3);
            b.loaded(ItemFactory.INVENTORY, 2, 4);
            first = new Snapshot(1, 11, 100, List.of(), a, new PlayerTradeMapper.Entry(1, 2, 0, 0, "[]", 10),
                    new Character.TradeStorage(storage, 1));
            second = new Snapshot(2, 12, Long.MAX_VALUE, List.of(), b,
                    new PlayerTradeMapper.Entry(2, 1, 100_000, 800, "[]", 10));
            when(connection.getAutoCommit()).thenReturn(true, false);
            when(storage.storageId()).thenReturn(23);
            when(trades.lockStorage(1, 11, 23)).thenReturn(23);
            when(trades.lockWallet(1, 11)).thenReturn(0L);
            when(trades.lockWallet(2, 12)).thenReturn(5L);
            when(trades.saveWallet(anyInt(), anyInt(), anyLong())).thenReturn(1);
            when(trades.insertPair(first.receipt(), second.receipt())).thenReturn(2);
            when(items.advanceVersion(anyInt(), anyInt(), anyLong())).thenReturn(1);
            mappers.when(() -> BorrowedMapper.call(eq(connection), eq(PlayerTradeMapper.class), any()))
                    .thenAnswer(call -> ((Function<PlayerTradeMapper, ?>) call.getArgument(2)).apply(trades));
            mappers.when(() -> BorrowedMapper.call(eq(connection), eq(ItemStoreMapper.class), any()))
                    .thenAnswer(call -> ((Function<ItemStoreMapper, ?>) call.getArgument(2)).apply(items));
        }

        public void close() { mappers.close(); }

        void unchanged() {
            assertEquals(3, a.revision());
            assertEquals(4, b.revision());
        }
    }

    @Test
    void bothInventoriesWalletsDirtyStorageAndReceiptsCommitOnce() throws Exception {
        try (Tx tx = new Tx()) {
            assertEquals(Outcome.COMMITTED, TradePersistence.save(tx.connection, tx.second, tx.first, () -> {
                tx.unchanged();
                return true;
            }));
            var ordered = inOrder(tx.trades, tx.items, tx.storage, tx.connection);
            ordered.verify(tx.connection).setAutoCommit(false);
            ordered.verify(tx.trades).saveWallet(1, 11, 100);
            ordered.verify(tx.trades).saveWallet(2, 12, Long.MAX_VALUE);
            ordered.verify(tx.items).advanceVersion(1, 1, 3);
            ordered.verify(tx.trades).lockStorage(1, 11, 23);
            ordered.verify(tx.storage).saveToDB(eq(tx.connection), any());
            ordered.verify(tx.items).advanceVersion(1, 2, 4);
            ordered.verify(tx.trades).insertPair(tx.first.receipt(), tx.second.receipt());
            ordered.verify(tx.connection).commit();
            verify(tx.connection, never()).rollback();
            assertEquals(4, tx.a.revision());
            assertEquals(5, tx.b.revision());
        }
    }

    @Test
    void missingWalletStaleContainerDirtyStorageFailureShortReceiptAndDisconnectRollBack() throws Exception {
        for (int scenario = 0; scenario < 5; scenario++) {
            try (Tx tx = new Tx()) {
                if (scenario == 0) when(tx.trades.lockWallet(2, 12)).thenReturn(null);
                if (scenario == 1) when(tx.items.advanceVersion(1, 2, 4)).thenReturn(0);
                if (scenario == 2) doThrow(new SQLException("storage")).when(tx.storage).saveToDB(any(), any());
                if (scenario == 3) when(tx.trades.insertPair(any(), any())).thenReturn(1);
                boolean current = scenario != 4;
                assertEquals(Outcome.FAILED, TradePersistence.save(tx.connection, tx.first, tx.second, () -> current));
                tx.unchanged();
                verify(tx.connection).rollback();
                verify(tx.connection, never()).commit();
                if (scenario == 4) verify(tx.trades).insertPair(tx.first.receipt(), tx.second.receipt());
            }
        }
    }

    @Test
    void commitExceptionDoesNotRetryOrPublishVersionsAndCloseCannotUndoSuccess() throws Exception {
        for (boolean lost : List.of(true, false)) {
            try (Tx tx = new Tx(); var database = mockStatic(DatabaseConnection.class)) {
                database.when(DatabaseConnection::getConnection).thenReturn(tx.connection);
                if (lost) doThrow(new SQLException("commit")).when(tx.connection).commit();
                doThrow(new SQLException("close")).when(tx.connection).close();
                assertEquals(lost ? Outcome.UNKNOWN : Outcome.COMMITTED,
                        TradePersistence.write(tx.first, tx.second, () -> true));
                verify(tx.connection).commit();
                verify(tx.trades).insertPair(tx.first.receipt(), tx.second.receipt());
                verify(tx.connection).close();
                if (lost) tx.unchanged();
                else assertEquals(5, tx.b.revision());
            }
        }
    }

    @Test
    void deletedStorageWrongAccountOrWorldCannotCommitAnInventoryOnlyWithdrawal() throws Exception {
        try (Tx tx = new Tx()) {
            when(tx.trades.lockStorage(1, 11, 23)).thenReturn(null);
            assertEquals(Outcome.FAILED, TradePersistence.save(tx.connection, tx.first, tx.second, () -> true));
            verify(tx.storage, never()).saveToDB(any(), any());
            verify(tx.trades, never()).insertPair(any(), any());
            verify(tx.connection).rollback();
            verify(tx.connection, never()).commit();
            tx.unchanged();
        }
    }

    @Test
    void storageMarksOnlyTheSavedRevisionAndOnlyAfterCommit() throws Exception {
        Character chr = mock(Character.class);
        when(chr.pendingTradeStorage()).thenCallRealMethod();
        doCallRealMethod().when(chr).tradeStorageCommitted(any());
        doCallRealMethod().when(chr).setUsedStorage();
        var storage = Character.class.getDeclaredField("storage");
        storage.setAccessible(true);
        storage.set(chr, mock(Storage.class));
        var version = Character.class.getDeclaredField("storageVersion");
        version.setAccessible(true);
        version.set(chr, new AtomicLong());
        synchronized (chr) {
            assertNull(chr.pendingTradeStorage());
            chr.setUsedStorage();
            var first = chr.pendingTradeStorage();
            assertEquals(first, chr.pendingTradeStorage());
            chr.setUsedStorage();
            chr.tradeStorageCommitted(first);
            var next = chr.pendingTradeStorage();
            assertEquals(2, next.version());
            chr.tradeStorageCommitted(next);
            assertNull(chr.pendingTradeStorage());
        }
    }
}
