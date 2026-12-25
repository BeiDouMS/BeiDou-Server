package org.gms.management;

import com.fasterxml.jackson.databind.json.JsonMapper;
import org.gms.controller.SideMenuController;
import org.gms.dao.entity.SideMenuDO;
import org.gms.dao.mapper.SideMenuMapper;
import org.gms.exception.BizException;
import org.gms.model.dto.SubmitBody;
import org.gms.service.SideMenuService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AdminSideMenuTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String SHORT = """
            {"schemaVersion":1,"revision":8,"items":[{"id":"mini","kind":"leaf","title":"菜单","action":"Builtin","arg":"dailygift"}]}
            """;
    private final SideMenuMapper mapper = mock(SideMenuMapper.class);
    private final SideMenuService service = spy(new SideMenuService(mapper));

    @BeforeEach void begin() {
        // Simulate transaction completion without opening a database or contacting game clients.
        doNothing().when(service).broadcast(anyInt(), anyString());
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach void end() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    @Test void bootstrapAndCompactCustomDocumentsUseTheActualDatabaseVersion() {
        assertEquals(0L, service.snapshot().get("revision"));
        assertEquals(0L, service.revision());
        assertEquals(service.defaultSeedJson(), service.snapshot().get("jsonText"));
        SideMenuDO seed = SideMenuDO.builder().id(1L).revision(1L).jsonText("{\"items\":[]}")
                .remark("init-seed-replaced-by-web").build();
        when(mapper.currentMenu()).thenReturn(seed);
        assertEquals(service.defaultSeedJson(), service.snapshot().get("jsonText"));
        seed.setRevision(8L);
        seed.setJsonText(SHORT);
        assertEquals(8L, service.snapshot().get("revision"));
        assertEquals(SHORT, service.snapshot().get("jsonText"));
    }

    @Test void firstPublicationAdvancesBeyondTheClientSeedAndBroadcastsOnlyAfterCommit() throws Exception {
        String body = SHORT.replace("\"revision\":8", "\"revision\":1");
        String stored = JSON.readTree(body).toString().replace("\"revision\":1", "\"revision\":4");
        when(mapper.initialize(4L, stored, "web-edit")).thenReturn(1);
        SubmitBody<Map<String, Object>> request = new SubmitBody<>("test", Map.of(
                "expectedRevision", 0, "remark", "web-edit", "jsonText", body));
        var response = new SideMenuController(service).save("v1", request);
        assertEquals(Map.of("revision", 4L), response.getData());
        verify(service, never()).broadcast(anyInt(), anyString());
        var synchronizations = TransactionSynchronizationManager.getSynchronizations();
        assertEquals(1, synchronizations.size());
        synchronizations.forEach(TransactionSynchronization::afterCommit);
        verify(service).broadcast(4, stored);
    }

    @Test void legacyEnvelopeCanSaveButRollbackNeverBroadcasts() {
        when(mapper.currentMenu()).thenReturn(SideMenuDO.builder().id(21L).revision(7L).build());
        when(mapper.replaceMenu(eq(21L), eq(7L), eq(8L), anyString(), eq(""))).thenReturn(1);
        assertEquals(8L, service.save(SHORT, null));
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(it -> it.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
        verify(service, never()).broadcast(anyInt(), anyString());
    }

    @Test void staleVersionAndConcurrentModificationDoNotQueueBroadcast() {
        when(mapper.currentMenu()).thenReturn(SideMenuDO.builder().id(5L).revision(7L).build());
        assertThrows(BizException.class, () -> service.save(SHORT, "", 6L));
        // Zero affected rows means another request committed after our read.
        assertThrows(BizException.class, () -> service.save(SHORT, "", 7L));
        verify(mapper).replaceMenu(eq(5L), eq(7L), eq(8L), anyString(), eq(""));
        when(mapper.currentMenu()).thenReturn(SideMenuDO.builder().id(5L).revision(8L).build());
        assertThrows(BizException.class, () -> service.save(SHORT, "", 7L));
        assertTrue(TransactionSynchronizationManager.getSynchronizations().isEmpty());
    }

    @Test void duplicateFirstInsertAndInvalidDocumentsFailBeforeBroadcast() {
        when(mapper.initialize(anyLong(), anyString(), anyString())).thenThrow(new DuplicateKeyException("duplicate"));
        assertThrows(BizException.class, () -> service.save(SHORT.replace("\"revision\":8", "\"revision\":1"), "", 0L));
        assertThrows(BizException.class, () -> service.save(SHORT + "{}", ""));
        when(mapper.currentMenu()).thenReturn(SideMenuDO.builder().id(5L).revision(7L).build());
        assertThrows(BizException.class, () -> service.save(SHORT.replace("菜单", "字".repeat(24000)), ""));
        assertThrows(BizException.class, () -> service.save(SHORT.replace("\"mini\"", "\"mini\",\"parentId\":{}"), ""));
        assertThrows(BizException.class, () -> service.save(SHORT.replace("\"mini\"", "\"mini\",\"enabled\":\"false\""), ""));
        assertThrows(BizException.class, () -> service.save("{\"revision\":1,\"items\":[]}", ""));
        assertThrows(BizException.class, () -> service.save(SHORT.replace("\"mini\"", "\"mini\",\"parentId\":\"missing\""), ""));
        assertThrows(BizException.class, () -> service.save(SHORT.replace("\"revision\":8", "\"revision\":8,\"revision\":9"), ""));
        verify(mapper, never()).replaceMenu(anyLong(), anyLong(), anyLong(), anyString(), anyString());
        assertTrue(TransactionSynchronizationManager.getSynchronizations().isEmpty());
    }
}
