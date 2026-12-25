package org.gms.portal.commerce;

import org.gms.exception.BizException;
import org.gms.model.dto.SubmitBody;
import org.gms.portal.commerce.Commerce.Product;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminProductTest extends CommerceTestContext {
    private static final String ID = "12345678-1234-4123-8123-123456789abc";
    private static final String REQUEST = """
            {"requestId":"%s","data":{"id":8,"kind":"TOPUP","title":"测试商品","description":"",
              "price":1250,"amount":100,"giftBagId":null,"durationDays":0,"version":3,"enabled":true}}
            """.formatted(ID).strip();
    private final CommerceService service = mock(CommerceService.class);
    private final ManagementCommerceController controller = new ManagementCommerceController(service);

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    @Test void onlyExplicitJsonBooleansMayPublishOrWithdraw() {
        when(service.save(any(Product.class))).thenAnswer(call -> call.getArgument(0));
        for (boolean enabled : new boolean[]{true, false}) {
            var response = controller.publish(bytes(REQUEST.replace("true", Boolean.toString(enabled))));
            assertEquals(20000, response.getCode());
            assertEquals(ID, response.getResponseId());
            assertEquals(enabled, response.getData().isEnabled());
            assertEquals(8L, response.getData().getId());
            assertEquals(3, response.getData().getVersion());
            assertEquals(1250, response.getData().getPrice());
        }
        verify(service, times(2)).save(any(Product.class));
        verify(service, never()).saveDraft(any());
    }

    @Test void missingNullAmbiguousAndCoercedStatesNeverReachTheService() {
        for (String body : List.of("null", "{}", REQUEST.replace(ID, "invalid"), REQUEST + "{}",
                REQUEST.replace(",\"enabled\":true", ""), REQUEST.replace("true", "null"),
                REQUEST.replace("true", "\"false\""), REQUEST.replace("true", "\"true\""),
                REQUEST.replace("true", "0"), REQUEST.replace("true", "1"),
                REQUEST.replace("true", "[]"), REQUEST.replace("true", "{}"),
                REQUEST.replace("true", "true,\"enabled\":false"))) {
            var error = assertThrows(BizException.class, () -> controller.publish(bytes(body)));
            assertEquals(40002, error.getErrorCode());
        }
        verifyNoInteractions(service);
    }

    @Test void draftEndpointUsesTheDraftOnlyService() {
        Product draft = new Product();
        draft.setEnabled(false);
        when(service.saveDraft(draft)).thenReturn(draft);
        assertSame(draft, controller.save(new SubmitBody<>(ID, draft)).getData());
        verify(service).saveDraft(draft);
        verify(service, never()).save(any());
    }
}
