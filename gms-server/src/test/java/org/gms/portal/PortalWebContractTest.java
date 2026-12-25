package org.gms.portal;

import jakarta.servlet.http.HttpServletRequest;
import org.gms.exception.BizException;
import org.gms.exception.GlobalExceptionHandler;
import org.gms.model.dto.SubmitBody;
import org.junit.jupiter.api.Test;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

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
}
