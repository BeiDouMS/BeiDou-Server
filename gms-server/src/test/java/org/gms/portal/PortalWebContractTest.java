package org.gms.portal;

import jakarta.servlet.http.HttpServletRequest;
import org.gms.dao.mapper.PartyQuestMapper;
import org.gms.exception.BizException;
import org.gms.exception.GlobalExceptionHandler;
import org.gms.model.dto.SubmitBody;
import org.gms.service.PartyQuestService;
import org.junit.jupiter.api.Test;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PortalWebContractTest {
    @Test
    void errorResponseRetainsOnlyTheParsedRequestId() throws Exception {
        var servlet = mock(HttpServletRequest.class);
        var received = new AtomicReference<Object>();
        doAnswer(call -> { received.set(call.getArgument(1)); return null; })
                .when(servlet).setAttribute(anyString(), any());
        when(servlet.getAttribute(anyString())).thenAnswer(call -> received.get());
        var handler = new GlobalExceptionHandler();
        var before = RequestContextHolder.getRequestAttributes();
        try {
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(servlet));
            handler.afterBodyRead(new SubmitBody<>("test-42", "sensitive"), null, null, null, null);
            var error = handler.bizExceptionHandler(servlet, new BizException(401, "unavailable"));
            assertEquals("test-42", error.getResponseId());
            assertEquals(401, error.getCode());
            assertNull(error.getData());
            assertNotEquals("sensitive", received.get());
            verify(servlet, never()).getReader();
            verify(servlet, never()).getInputStream();
        } finally {
            RequestContextHolder.setRequestAttributes(before);
        }
    }

    @Test
    void partyQuestQueriesReadOnceAndBoundTheVisitPage() {
        var mapper = mock(PartyQuestMapper.class);
        var service = new PartyQuestService(mapper);
        var saved = new PartyQuestMapper.ChainConfig("AmoriaPQ", 3, false, "original");
        when(mapper.configs(anyList())).thenReturn(List.of(saved));
        var rows = service.getChains();
        verify(mapper, times(1)).configs(anyList());
        assertTrue(rows.size() > 1);
        assertTrue(rows.stream().allMatch(row -> row.get("remark") instanceof String));
        assertTrue(rows.stream().anyMatch(row -> "original".equals(row.get("remark"))
                && Integer.valueOf(3).equals(row.get("dailyLimit")) && Boolean.FALSE.equals(row.get("enabled"))));
        service.queryVisits(null, null, null, null, null, null, -20, Integer.MAX_VALUE);
        verify(mapper).visits(null, null, null, null, null, null, 0, 100);
    }

    @Test
    void unknownChainOrOutOfRangeLimitNeverReachesTheMapper() {
        var mapper = mock(PartyQuestMapper.class);
        var service = new PartyQuestService(mapper);
        assertFalse(service.setConfig("unknown", 1, true, "admin", null));
        assertFalse(service.setConfig("AmoriaPQ", 100, true, "admin", null));
        verifyNoInteractions(mapper);
        when(mapper.logConfig(anyString(), anyString(), anyString())).thenReturn(1);
        assertTrue(service.setConfig("AmoriaPQ", 0, true, "admin", null));
        verify(mapper).logConfig("admin", "AmoriaPQ", "limit=0, enabled=true");
    }
}
