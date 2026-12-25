package org.gms.service;

import org.apache.ibatis.session.Configuration;
import org.gms.dao.VCoreDAO;
import org.gms.dao.mapper.persistence.VCoreDataMapper;
import org.gms.dao.model.StoreRow;
import org.gms.service.persistence.VCoreDataService;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class VCoreLoadTest {
    @Test
    void readsColumnLabelsWithoutSqlQuoting() throws Exception {
        var config = new Configuration();
        config.addMapper(VCoreDataMapper.class);
        String namespace = VCoreDataMapper.class.getName() + ".";
        assertTrue(config.getMappedStatement(namespace + "loadCoresSelectVcores")
                .getBoundSql(null).getSql().contains(" AS core_lock"));
        assertTrue(config.getMappedStatement(namespace + "loadSlotExtendSelectVmatrixslots")
                .getBoundSql(null).getSql().contains(" AS slot_extend"));
        Connection db = mock(Connection.class);
        var store = mock(VCoreDataService.class);
        var core = new StoreRow();
        for (String column : List.of("vcoreid", "level", "exp", "skill1", "skill2", "skill3", "dateexpire", "slot", "idx")) {
            core.put(column, 0);
        }
        core.put("core_lock", 1);
        var slot = new StoreRow();
        slot.put("slot", 3);
        slot.put("slot_extend", 4);
        when(store.loadCoresSelectVcores(-12)).thenReturn(List.of(core));
        when(store.loadSlotExtendSelectVmatrixslots(-12)).thenReturn(List.of(slot));
        try (var source = mockStatic(VCoreDataService.class)) {
            source.when(() -> VCoreDataService.using(db)).thenReturn(store);
            assertEquals(1, VCoreDAO.loadCores(db, -12).get(0).getLock());
            assertEquals(4, VCoreDAO.loadSlotExtend(db, -12, 6)[3]);
        }
    }

    @Test
    void failedSlotReadPublishesNothing() throws Exception {
        try (var source = mockStatic(VCoreDataService.class)) {
            Connection db = mock(Connection.class);
            var store = mock(VCoreDataService.class);
            when(store.connection()).thenReturn(db);
            source.when(VCoreDataService::open).thenReturn(store);
            source.when(() -> VCoreDataService.using(db)).thenReturn(store);
            when(store.loadSlotExtendSelectVmatrixslots(-13)).thenThrow(new SQLException("slots"));
            assertFalse(VCoreDAO.loadAll(-13, 6, c -> fail(), f -> fail(), s -> fail(), p -> fail()));
            verify(store).loadSlotExtendSelectVmatrixslots(-13);
            verify(store, never()).loadAllSelectVmatrixslots(anyInt());
        }
    }

    @Test
    void blocksWritesAfterReadFailureAndRetriesAtLogin() throws Exception {
        int id = -14;
        VCoreService.clear(id);
        try (var source = mockStatic(VCoreDataService.class)) {
            Connection db = mock(Connection.class);
            var store = mock(VCoreDataService.class);
            when(store.connection()).thenReturn(db);
            source.when(VCoreDataService::open).thenThrow(new SQLException("offline")).thenReturn(store);
            source.when(() -> VCoreDataService.using(db)).thenReturn(store);
            VCoreService.load(id);
            assertEquals(0, VCoreService.ensureInitialCores(id, List.of(400011001)));
            VCoreService.touch(id);
            source.verify(VCoreDataService::open, times(1));
            VCoreService.load(id);
            assertTrue(VCoreService.loadOnce(id));
            assertTrue(VCoreService.getCores(id).isEmpty());
            source.verify(VCoreDataService::open, times(2));
            verify(store, never()).saveCoresDeleteVcores(anyInt());
            verify(db, never()).commit();
        } finally {
            VCoreService.clear(id);
        }
    }

    @Test
    void rollbackDoesNotPublishInitialCores() throws Exception {
        int id = -15;
        VCoreService.clear(id);
        try (var source = mockStatic(VCoreDataService.class)) {
            Connection db = mock(Connection.class);
            var store = mock(VCoreDataService.class);
            when(store.connection()).thenReturn(db);
            source.when(VCoreDataService::open).thenReturn(store);
            source.when(() -> VCoreDataService.using(db)).thenReturn(store);
            when(store.saveCoresDeleteVcores(id)).thenThrow(new SQLException("read-only"));
            assertTrue(VCoreService.loadOnce(id));
            assertEquals(0, VCoreService.ensureInitialCores(id, List.of(400011001)));
            assertTrue(VCoreService.getCores(id).isEmpty());
            verify(store).saveCoresDeleteVcores(id);
            verify(db).rollback();
            verify(db, never()).commit();
        } finally {
            VCoreService.clear(id);
        }
    }
}
