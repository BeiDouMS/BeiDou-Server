package org.gms.management;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.gms.controller.GiftBagController;
import org.gms.dao.entity.GiftBagDO;
import org.gms.dao.mapper.GiftBagAdminMapper;
import org.gms.dao.mapper.GiftBagAdminMapper.Bag;
import org.gms.exception.BizException;
import org.gms.management.GiftBagAdminService.Form;
import org.gms.management.GiftBagAdminService.Switch;
import org.gms.management.GiftBagAdminService.Target;
import org.gms.service.GiftBagService;
import org.gms.service.UserDetailsImpl;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminGiftBagTest {
    private static final String ROOT = "/management/v1/giftbags/";
    private static final String JSON = "{\"nx\":1,\"items\":[{\"id\":2000000,\"qty\":3,\"period\":300}]}";

    @Test void actionsAreSeparatedAndDoNotOpenLegacyWrites() {
        assertEquals("game:gift:list", AdminPolicy.required("GET " + ROOT + "list"));
        assertEquals("game:gift:add", AdminPolicy.required("POST " + ROOT + "create"));
        for (String action : List.of("edit", "toggle", "remove")) {
            assertEquals("game:gift:" + action, AdminPolicy.required("POST " + ROOT + action));
        }
        for (String path : List.of("POST /giftbag/v1/save", "GET /giftbag/v1/list",
                "DELETE /giftbag/v1/delete/{id}", "POST /giftbag/v1/toggle/{id}")) {
            assertEquals(AdminPermissions.INTERNAL, AdminPolicy.required(path));
        }
    }

    private static String envelope(String payload) {
        return "{\"requestId\":\"cfc52917-e935-4313-bdf2-e217f2a14136\",\"data\":" + payload + "}";
    }

    @Test void rejectsMalformedNumbersUnknownFieldsAndActorSpoofing() {
        for (String payload : List.of("{\"id\":1.2}", "{\"id\":\"1\"}", "{\"enabled\":1}",
                "{\"id\":1,\"id\":2}", "{\"createBy\":\"other\"}", "{\"sponsorPrice\":0.5}")) {
            byte[] request = envelope(payload).getBytes(StandardCharsets.UTF_8);
            assertThrows(BizException.class, () -> GiftBagAdminController.parse(request, Form.class));
        }
        String request = envelope("{\"id\":1,\"revision\":\"v1\",\"enabled\":0}");
        for (String bad : List.of(request + "{}", request.replace("cfc52917", "short"), envelope("null"))) {
            assertThrows(BizException.class, () -> GiftBagAdminController.parse(bad.getBytes(StandardCharsets.UTF_8), Switch.class));
        }
        var result = GiftBagAdminController.parse(request.getBytes(StandardCharsets.UTF_8), Switch.class);
        assertEquals(new Switch(1L, "v1", 0), result.getData());
    }

    @Test void legacyRawAndWrappedFormsUseTheSameProtectedService() throws Exception {
        var json = new ObjectMapper();
        var writes = mock(GiftBagAdminService.class);
        var reader = mock(GiftBagService.class);
        var controller = new GiftBagController(reader, writes);
        var user = new UserDetailsImpl(9, "owner", "", List.of());
        var raw = json.createObjectNode().put("name", "Spring").put("exchangeStart", "")
                .put("exchangeEnd", "").put("rewardJson", JSON).put("createBy", "other");
        var wrapped = json.createObjectNode().put("requestId", "legacy");
        wrapped.set("data", raw);
        var saved = new GiftBagDO();
        when(writes.legacySave(form(1, null, null), null, "owner")).thenReturn(saved);
        assertSame(saved, controller.save(raw, user).getData());
        assertSame(saved, controller.save(wrapped, user).getData());
        assertThrows(BizException.class, () -> controller.save(raw.deepCopy().put("id", 2.2), user));
        verify(writes, times(2)).legacySave(form(1, null, null), null, "owner");
        controller.delete(7L);
        controller.toggle(7L);
        verify(writes).legacyRemove(7L);
        verify(writes).legacyToggle(7L);
        verifyNoInteractions(reader);
    }

    @Test void rewardContractPreservesLegacyBytesAndRejectsInvalidItems() {
        assertEquals(JSON, GiftBagAdminRewards.normalize(JSON, false));
        assertEquals("{}", GiftBagAdminRewards.normalize(null, true));
        for (String value : List.of("", "{}", "{\"nx\":0}", "{\"nx\":1,\"nx\":2}", "{\"money\":1}",
                "{\"nx\":1.3}", "{\"nx\":2147483648}", "{\"nx\":-1}", JSON + "{}",
                JSON.replace("2000000", "1000001"), JSON.replace("2000000", "5000001"),
                JSON.replace(":3,", ":0,"), JSON.replace(":300", ":-1"),
                JSON.replace(":3,", ":32768,"), "{\"items\":[" + "{\"id\":2000000},".repeat(20) + "{\"id\":2000000}]}")) {
            assertThrows(BizException.class, () -> GiftBagAdminRewards.normalize(value, false), value);
        }
    }

    @Test void checksDatetimeRangeAndClearsPermanentDatesExplicitly() {
        String start = "2028-02-29 11:22:33", end = "2028-03-01 00:00:00";
        assertEquals(start, GiftBagAdminService.validated(form(2, start, end)).getExchangeStart());
        assertNull(GiftBagAdminService.validated(form(1, null, null)).getExchangeEnd());
        for (var invalid : List.of(form(1, start, end), form(2, end, start), form(2, start, start),
                form(2, null, end), form(2, start, null), form(2, "2027-02-29 00:00:00", end),
                form(2, "2027-01-01 24:00:00", end), form(3, null, null))) {
            assertThrows(BizException.class, () -> GiftBagAdminService.validated(invalid));
        }
    }

    @Test void staleReferencesAndMissingNameLockFailClosed() {
        var mapper = mock(GiftBagAdminMapper.class);
        var service = new GiftBagAdminService(mapper);
        assertThrows(BizException.class, () -> service.create(form(1, null, null), "admin"));
        assertThrows(BizException.class, () -> service.list("", 2, 1, 100));
        assertThrows(BizException.class, () -> service.list("", null, 0, 20));
        assertThrows(BizException.class, () -> service.list("", null, 1, 101));
        Bag bag = new Bag();
        bag.setId(5L);
        bag.setRevision("new");
        bag.setEnabled(1);
        when(mapper.lock(5L)).thenReturn(bag);
        when(mapper.linked(5L, true)).thenReturn(true);
        when(mapper.linked(5L, false)).thenReturn(true);
        assertThrows(BizException.class, () -> service.remove(new Target(5L, "old")));
        assertThrows(BizException.class, () -> service.remove(new Target(5L, "new")));
        assertThrows(BizException.class, () -> service.toggle(new Switch(5L, "new", 0)));
        assertThrows(BizException.class, () -> service.toggle(new Switch(5L, "new", 1)));
        verify(mapper, never()).create(any(), anyString());
        verify(mapper, never()).remove(anyLong());
        verify(mapper, never()).toggle(anyLong(), anyInt());
    }

    private static Form form(int mode, String start, String end) {
        return new Form(null, null, "Spring", "", JSON, mode, start, end, 0);
    }
}
