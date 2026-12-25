package org.gms.service;

import org.gms.client.inventory.ItemFactory;
import org.gms.dao.mapper.ItemStoreMapper;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ItemContainerVersionTest {
    @Test void sharedTransactionAdvancesEachContainerOnlyOnceOnMultipleTransfers() throws SQLException {
        var source = new ItemContainerVersion();
        source.loaded(ItemFactory.STORAGE, 31, 6);
        var target = new ItemContainerVersion();
        target.loaded(ItemFactory.INVENTORY, 44, 2);
        var mapper = mock(ItemStoreMapper.class);
        var con = mock(Connection.class);
        when(mapper.advanceVersion(1, 44, 2)).thenReturn(1);
        when(mapper.advanceVersion(2, 31, 6)).thenReturn(1);
        var batch = new ItemContainerVersion.Batch();
        batch.track(110L, new ItemContainerVersion.Link(source), target);
        batch.track(111L, new ItemContainerVersion.Link(source), target);
        batch.advance(con, mapper, 1, false, 44, target.snapshot());
        batch.release(mapper, 110L, 2, 31);
        batch.release(mapper, 111L, 2, 31);
        batch.advance(con, mapper, 2, true, 31, source.snapshot());
        assertEquals(6, source.revision());
        assertEquals(2, target.revision());
        batch.committed();
        assertEquals(7, source.revision());
        assertEquals(3, target.revision());
        verify(mapper).advanceVersion(2, 31, 6);
        verify(mapper).advanceVersion(1, 44, 2);
    }

    @Test void frozenSnapshotDoesNotInheritNextCommitAndRollbackCanRetry() throws SQLException {
        var version = new ItemContainerVersion();
        version.loaded(ItemFactory.INVENTORY, 31, 4);
        var frozen = version.snapshot();
        var mapper = mock(ItemStoreMapper.class);
        var con = mock(Connection.class);
        when(mapper.advanceVersion(1, 31, 4)).thenReturn(1);
        new ItemContainerVersion.Batch().advance(con, mapper, 1, false, 31, frozen);
        assertEquals(4, version.revision());
        var retry = new ItemContainerVersion.Batch();
        retry.advance(con, mapper, 1, false, 31, frozen);
        retry.committed();
        retry.committed();
        assertEquals(5, version.revision());
        assertEquals(4, frozen.revision());
        assertThrows(ItemContainerVersion.Conflict.class, () ->
                new ItemContainerVersion.Batch().advance(con, mapper, 1, false, 31, frozen));
        verify(mapper, times(2)).advanceVersion(1, 31, 4);
    }

    @Test void differentOwnerOrConnectionCannotBorrowAnotherTransaction() throws SQLException {
        var version = new ItemContainerVersion();
        version.loaded(ItemFactory.STORAGE, 43, 7);
        var mapper = mock(ItemStoreMapper.class);
        var con = mock(Connection.class);
        var batch = new ItemContainerVersion.Batch();
        when(mapper.advanceVersion(2, 43, 7)).thenReturn(1);
        assertThrows(ItemContainerVersion.Conflict.class, () -> batch.advance(con, mapper, 2, true, 44, version));
        assertThrows(ItemContainerVersion.Conflict.class, () -> batch.advance(con, mapper, 1, false, 43, version));
        verifyNoInteractions(mapper);
        batch.advance(con, mapper, 2, true, 43, version);
        assertThrows(ItemContainerVersion.Conflict.class,
                () -> batch.advance(mock(Connection.class), mapper, 2, true, 43, version));
        assertThrows(SQLException.class, () -> version.loaded(ItemFactory.STORAGE, 43, 8));
        assertEquals(7, version.revision());
    }
}
