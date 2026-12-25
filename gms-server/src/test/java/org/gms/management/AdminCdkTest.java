package org.gms.management;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.gms.dao.entity.GiftBagDO;
import org.gms.dao.mapper.CdkAdminMapper.Batch;
import org.gms.dao.mapper.CdkAdminMapper.Code;
import org.gms.dao.mapper.CommerceGameMapper;
import org.gms.dao.mapper.GiftBagAdminMapper;
import org.gms.exception.BizException;
import org.gms.management.CdkAdminService.Create;
import org.gms.management.CdkAdminService.Page;
import org.gms.service.CdkService;
import org.gms.service.GiftBagService;
import org.gms.service.UserDetailsImpl;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminCdkTest {
    private static final byte[] EXPORT = """
            {"requestId":"5944c8ed-e4b1-4696-aeec-e5414c9c71ba","data":{"id":"7"}}
            """.getBytes(StandardCharsets.UTF_8);

    @Test void exportRequiresBothPermissionsAndIsNotCached() {
        var service = mock(CdkAdminService.class);
        var access = mock(AccessService.class);
        var controller = new CdkAdminController(service, access);
        var actor = new UserDetailsImpl(5, "admin", "", List.of());
        var response = mock(HttpServletResponse.class);
        for (String key : List.of("game:cdk:export", "game:cdk:codes")) {
            when(access.permissions(5)).thenReturn(new AdminPermissions(Set.of("fixture"), Set.of("game:cdk:list", key)));
            assertThrows(BizException.class, () -> controller.export(actor, EXPORT, response));
        }
        verifyNoInteractions(service);
        when(access.permissions(5)).thenReturn(new AdminPermissions(Set.of("fixture"),
                Set.of("game:cdk:list", "game:cdk:codes", "game:cdk:export")));
        when(service.codes(7, 1, 0, true)).thenReturn(new Page<>(List.of(), 0));
        assertEquals(20000, controller.export(actor, EXPORT, response).getCode());
        verify(response, atLeastOnce()).setHeader("Cache-Control", "no-store, private");
        verify(service).codes(7, 1, 0, true);
    }

    @Test void batchProjectionAndDebugStringDoNotContainCodes() throws Exception {
        var row = new Batch("7", "Batch", 10, "0", 100, 4, 2, "", null, null, 1, "issuer", "");
        var json = new ObjectMapper().readTree(new ObjectMapper().writeValueAsBytes(row));
        for (String field : List.of("code", "codes", "rewardJson", "characterId", "exchangeIp")) {
            assertFalse(json.has(field));
        }
        var code = new Code("7", "0123456789ABCDEF0000", 1, 2, 0);
        assertFalse(code.toString().contains(code.code()));
    }

    @Test void legacyCreationLocksTheBagBeforeExistingWindowValidation() {
        var game = mock(CommerceGameMapper.class);
        var bags = mock(GiftBagService.class);
        var service = new CdkService(null, game, null, null, null, null, null, bags, null, null);
        var bag = new GiftBagDO();
        bag.setEnabled(0);
        when(game.lockBag(77L)).thenReturn(null, bag);
        Runnable submit = () -> service.createBatch("Legacy", 1, "{}", 77L, null, null, 1, 1, "", "admin");
        assertThrows(IllegalStateException.class, submit::run);
        assertThrows(IllegalStateException.class, submit::run);
        verifyNoInteractions(bags);
        verify(game, times(2)).lockBag(77L);
        clearInvocations(game);
        bag.setEnabled(1);
        var stop = new IllegalArgumentException("STOP_BEFORE_INSERT");
        doThrow(stop).when(bags).validateBagWithinRange(77L, null, null);
        assertSame(stop, assertThrows(IllegalArgumentException.class, submit::run));
        var order = inOrder(game, bags);
        order.verify(game).lockBag(77L);
        order.verify(bags).validateBagWithinRange(77L, null, null);
    }

    @Test void invalidEnvelopeAndUntrustedNumbersAreRejected() {
        for (String data : List.of(
                "{\"id\":\"1\",\"pageNo\":1.1,\"pageSize\":20}",
                "{\"id\":\"1\",\"pageNo\":1,\"pageSize\":20,\"admin\":3}",
                "{\"id\":\"1\",\"id\":\"2\",\"pageNo\":1,\"pageSize\":20}")) {
            byte[] payload = ("{\"requestId\":\"5944c8ed-e4b1-4696-aeec-e5414c9c71ba\",\"data\":" + data + "}")
                    .getBytes(StandardCharsets.UTF_8);
            assertThrows(BizException.class, () -> CdkAdminService.parse(payload, CdkAdminService.Detail.class));
        }
        for (String id : List.of("-1", "0", "001", "9223372036854775808", "1.0")) {
            assertThrows(BizException.class, () -> CdkAdminService.id(id));
        }
        assertEquals(7L, CdkAdminService.id("7"));
    }

    @Test void limitsRewardsAndDateWindowsMustBeValid() {
        for (var form : List.of(
                form(0, 1, "0", null, null, "{\"nx\":1}"),
                form(10001, 1, "0", null, null, "{\"nx\":1}"),
                form(10000, Integer.MAX_VALUE, "0", null, null, "{\"nx\":1}"),
                form(1, 1, "0", null, null, "{}"),
                form(1, 1, "0", null, null, "{\"nx\":1,\"nx\":2}"),
                form(1, 1, "0", null, null, "{\"items\":[{\"id\":1000001,\"qty\":2}]}"),
                form(1, 1, "0", "2099-02-29 00:00:00", null, "{\"nx\":1}"),
                form(1, 1, "0", null, "2001-01-01 00:00:00", "{\"nx\":1}"),
                form(1, 1, "77", null, null, "{\"nx\":1}"),
                form(1, 1, "77", "2099-01-03 00:00:00", "2099-01-01 00:00:00", "{}"))) {
            assertThrows(BizException.class, () -> CdkAdminService.prepare(form, "admin"));
        }
        var batch = CdkAdminService.prepare(form(10000, 2, "77",
                "2099-01-01 00:00:00", "2099-01-10 00:00:00", "{}"), "admin");
        var bag = new GiftBagAdminMapper.Bag();
        bag.setEnabled(1);
        bag.setExchangeMode(1);
        bag.setRewardJson("{\"nx\":10}");
        assertThrows(BizException.class, () -> CdkAdminService.validateBag(bag, batch));
        bag.setExchangeMode(2);
        bag.setExchangeStart("2099-01-01 00:00:00");
        bag.setExchangeEnd("2099-01-10 00:00:00");
        CdkAdminService.validateBag(bag, batch);
        bag.setExchangeEnd("2099-01-10 00:00:01");
        assertThrows(BizException.class, () -> CdkAdminService.validateBag(bag, batch));
    }

    private static Create form(int count, int max, String bag, String start, String end, String reward) {
        return new Create("Batch", 0, bag, "0".equals(bag) ? "" : "a".repeat(64), count, max, start, end, "", reward);
    }
}
