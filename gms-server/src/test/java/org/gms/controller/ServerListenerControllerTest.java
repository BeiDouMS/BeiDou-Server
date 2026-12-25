package org.gms.controller;

import com.fasterxml.jackson.databind.node.DoubleNode;
import org.gms.controller.ServerController.ListenerChange;
import org.gms.controller.ServerController.ListenerDelay;
import org.gms.exception.BizException;
import org.gms.model.dto.SubmitBody;
import org.gms.net.netty.GameListenerControl.State;
import org.gms.service.ServerService;
import org.gms.service.ServerService.ListenerStatus;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ServerListenerControllerTest {
    private final ApplicationContext spring = mock(ApplicationContext.class);
    private final ServerService service = mock(ServerService.class);
    private final ServerController controller = new ServerController(spring, service);

    @Test
    void listenerWritesArePostOnlyAndNeverTargetTheSpringContext() {
        var paths = new HashSet<String>();
        var mappings = new RequestMappingHandlerMapping() {
            void collect() {
                for (var method : ServerController.class.getDeclaredMethods()) {
                    var mapping = getMappingForMethod(method, ServerController.class);
                    if (mapping == null) continue;
                    for (var path : mapping.getPatternValues()) {
                        if (!path.startsWith("/server/v1/listeners")) continue;
                        for (var verb : mapping.getMethodsCondition().getMethods()) paths.add(verb + " " + path);
                    }
                }
            }
        };
        mappings.collect();
        assertEquals(Set.of("GET /server/v1/listeners", "POST /server/v1/listeners/start",
                "POST /server/v1/listeners/stop", "POST /server/v1/listeners/schedule",
                "POST /server/v1/listeners/cancel"), paths);
        var before = new ListenerStatus(State.RUNNING, "a", 3, 3, null, false);
        var stopped = new ListenerStatus(State.STOPPED, "b", 0, 3, null, false);
        var restored = new ListenerStatus(State.RUNNING, "c", 3, 3, null, false);
        when(service.listeners()).thenReturn(before);
        when(service.changeListeners(false, "a")).thenReturn(stopped);
        when(service.changeListeners(true, "b")).thenReturn(restored);
        assertEquals(before, controller.listeners().getData());
        String requestId = UUID.randomUUID().toString();
        var receipt = controller.stopListeners(new SubmitBody<>(requestId, new ListenerChange("a")));
        assertEquals(requestId, receipt.getResponseId());
        assertEquals(stopped, receipt.getData());
        assertEquals(restored, controller.startListeners(
                new SubmitBody<>(UUID.randomUUID().toString(), new ListenerChange("b"))).getData());
        verifyNoInteractions(spring);
    }

    @Test
    void invalidEnvelopesCannotBeginAChange() {
        String id = UUID.randomUUID().toString();
        assertThrows(BizException.class, () -> controller.startListeners(null));
        assertThrows(BizException.class, () -> controller.stopListeners(new SubmitBody<>(id, null)));
        assertThrows(BizException.class, () -> controller.stopListeners(new SubmitBody<>(id, new ListenerChange(" "))));
        assertThrows(BizException.class, () -> controller.startListeners(new SubmitBody<>("bad", new ListenerChange("b"))));
        assertThrows(BizException.class, () -> controller.schedulePause(
                new SubmitBody<>(id, new ListenerDelay("a", DoubleNode.valueOf(1.5))), null));
        assertThrows(BizException.class, () -> controller.cancelPause(new SubmitBody<>(id, new ListenerChange(""))));
        verifyNoInteractions(service, spring);
    }
}
