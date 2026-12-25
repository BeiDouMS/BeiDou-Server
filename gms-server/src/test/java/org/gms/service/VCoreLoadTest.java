package org.gms.service;

import org.gms.dao.VCoreDAO;
import org.gms.util.DatabaseConnection;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class VCoreLoadTest {
    @Test
    void readsColumnLabelsWithoutSqlQuoting() throws Exception {
        Connection db = mock(Connection.class);
        PreparedStatement cores = mock(PreparedStatement.class);
        PreparedStatement slots = mock(PreparedStatement.class);
        when(db.prepareStatement(contains(" AS core_lock"))).thenReturn(cores);
        when(db.prepareStatement(contains(" AS slot_extend"))).thenReturn(slots);
        ResultSet row = mock(ResultSet.class);
        when(cores.executeQuery()).thenReturn(row);
        when(slots.executeQuery()).thenReturn(row);
        when(row.next()).thenReturn(true, false, true, false);
        when(row.getInt("core_lock")).thenReturn(1);
        when(row.getInt("slot")).thenReturn(3);
        when(row.getInt("slot_extend")).thenReturn(4);
        assertEquals(1, VCoreDAO.loadCores(db, -12).get(0).getLock());
        assertEquals(4, VCoreDAO.loadSlotExtend(db, -12, 6)[3]);
    }

    @Test
    void failedSlotReadPublishesNothing() throws Exception {
        try (var source = mockStatic(DatabaseConnection.class)) {
            Connection db = mock(Connection.class);
            source.when(DatabaseConnection::getConnection).thenReturn(db);
            PreparedStatement empty = mock(PreparedStatement.class);
            when(empty.executeQuery()).thenReturn(mock(ResultSet.class));
            when(db.prepareStatement(anyString())).thenReturn(empty);
            when(db.prepareStatement(contains("vmatrixslots"))).thenThrow(new SQLException("slots"));
            assertFalse(VCoreDAO.loadAll(-13, 6, c -> fail(), f -> fail(), s -> fail()));
            verify(db).prepareStatement(contains("vmatrixslots"));
        }
    }

    @Test
    void blocksWritesAfterReadFailureAndRetriesAtLogin() throws Exception {
        int id = -14;
        VCoreService.clear(id);
        try (var source = mockStatic(DatabaseConnection.class)) {
            Connection db = mock(Connection.class);
            PreparedStatement empty = mock(PreparedStatement.class);
            when(empty.executeQuery()).thenReturn(mock(ResultSet.class));
            when(db.prepareStatement(anyString())).thenReturn(empty);
            source.when(DatabaseConnection::getConnection).thenThrow(new SQLException("offline")).thenReturn(db);
            VCoreService.load(id);
            assertEquals(0, VCoreService.ensureInitialCores(id, List.of(400011001)));
            VCoreService.touch(id);
            source.verify(DatabaseConnection::getConnection, times(1));
            VCoreService.load(id);
            assertTrue(VCoreService.loadOnce(id));
            assertTrue(VCoreService.getCores(id).isEmpty());
            verify(db, never()).commit();
        } finally {
            VCoreService.clear(id);
        }
    }

    @Test
    void rollbackDoesNotPublishInitialCores() throws Exception {
        int id = -15;
        VCoreService.clear(id);
        try (var source = mockStatic(DatabaseConnection.class)) {
            Connection db = mock(Connection.class);
            source.when(DatabaseConnection::getConnection).thenReturn(db);
            PreparedStatement empty = mock(PreparedStatement.class);
            when(empty.executeQuery()).thenReturn(mock(ResultSet.class));
            when(db.prepareStatement(anyString())).thenReturn(empty);
            when(db.prepareStatement(startsWith("DELETE"))).thenThrow(new SQLException("read-only"));
            assertTrue(VCoreService.loadOnce(id));
            assertEquals(0, VCoreService.ensureInitialCores(id, List.of(400011001)));
            assertTrue(VCoreService.getCores(id).isEmpty());
            verify(db).rollback();
        } finally {
            VCoreService.clear(id);
        }
    }
}
