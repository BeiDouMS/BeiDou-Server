package org.gms.management;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.gms.dao.mapper.PlayerGrantMapper;
import org.gms.exception.BizException;
import org.gms.service.GiveService;
import org.gms.service.UserDetailsImpl;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.MediaType;
import org.springframework.http.converter.ByteArrayHttpMessageConverter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.context.request.NativeWebRequest;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminGrantTest {
    private static final String ID = "07866c89-2f24-4db8-b276-991c621f5ed4";
    private static final String ALL = """
            {"playerId":0,"type":3,"quantity":100}
            """.strip();

    private static byte[] body(String grant) {
        return ("""
                {"requestId":"%s","data":{"previous":"","grant":%s}}
                """.formatted(ID, grant)).getBytes(StandardCharsets.UTF_8);
    }

    private static PlayerGrantService.Form form(String grant) {
        return PlayerGrantService.parse(body(grant), PlayerGrantService.Form.class).getData();
    }

    @Test void onlyAdminOwnerAndNoClientActor() {
        for (String path : List.of("GET /management/v1/grants/latest", "POST /management/v1/grants",
                "POST /management/v1/grants/check")) assertEquals(AdminPermissions.INTERNAL, AdminPolicy.required(path));
        var service = mock(PlayerGrantService.class);
        var controller = new PlayerGrantController(service);
        var admin = new UserDetailsImpl(25, "owner", "", List.of());
        assertThrows(BizException.class, () -> controller.latest(null));
        assertThrows(BizException.class, () -> controller.submit(admin, body(ALL.replace("{", "{\"actor\":2,"))));
        byte[] forged = new String(body(ALL), StandardCharsets.UTF_8)
                .replace("\"previous\"", "\"actor\":2,\"previous\"").getBytes(StandardCharsets.UTF_8);
        assertThrows(BizException.class, () -> controller.submit(admin, forged));
        verifyNoInteractions(service);
        assertEquals(ID, controller.submit(admin, body(ALL)).getResponseId());
        verify(service).submit(eq(25), eq(ID), any());
    }

    @Test void rejectAmbiguousTargetsBadRequestIdsAndUnsupportedTypesBeforeReservation() {
        var mapper = mock(PlayerGrantMapper.class);
        var give = mock(GiveService.class);
        var service = new PlayerGrantService(mapper, give, mock(PlatformTransactionManager.class));
        for (String invalid : List.of(ID.toUpperCase(), "1-2-3-4-5", "", ID + " ")) {
            assertThrows(BizException.class, () -> service.submit(1, invalid, form(ALL)));
            assertThrows(BizException.class, () -> service.submit(1, ID,
                    new PlayerGrantService.Form(invalid + "x", form(ALL).grant())));
        }
        for (String grant : List.of(
                ALL.replace(":0", ":0.7"), ALL.replace(":0", ":1,\"playerId\":0"),
                ALL.replace(":0", ":1"), ALL.replace(":3", ":11"),
                ALL.replace(":100", ":0"), ALL.replace(":0", ":0,\"worldId\":0"),
                "{\"playerId\":1,\"worldId\":0,\"type\":14,\"quantity\":1}",
                "{\"playerId\":0,\"type\":5,\"id\":5000001,\"quantity\":1}",
                "{\"playerId\":0,\"type\":6,\"id\":1000001}")) {
            assertThrows(BizException.class, () -> service.submit(1, ID, form(grant)), grant);
        }
        verifyNoInteractions(mapper, give);
    }

    private static final String GEAR = """
                {"playerId":15,"player":"alice","worldId":0,"type":6,"id":1002024,"str":0,"dex":0,
                 "int":2,"luk":2,"hp":0,"mp":0,"pAtk":1,"mAtk":2,"pDef":3,"mDef":4,"acc":0,
                 "avoid":0,"hands":0,"speed":0,"jump":0,"upgradeSlot":7,"expire":-1}
                """;

    @Test void preserveEquipmentAttributesAndAcceptSingleTargetRate() {
        var equipment = form(GEAR).grant();
        PlayerGrantService.validate(equipment);
        assertEquals((short) 1, equipment.getPAtk().shortValue());
        assertEquals((short) 2, equipment.get_int().shortValue());
        assertThrows(BizException.class, () -> form(GEAR.replace("\"pAtk\":1", "\"pAtk\":32768")));
        assertThrows(BizException.class, () -> PlayerGrantService.validate(form(
                GEAR.replace("\"upgradeSlot\":7", "\"upgradeSlot\":-1")).grant()));
        assertThrows(BizException.class, () -> PlayerGrantService.validate(form(
                GEAR.replace("\"worldId\":0", "\"worldId\":1")).grant()));
        assertThrows(BizException.class, () -> PlayerGrantService.validate(form(
                GEAR.replace("alice", " ")).grant()));
        var rate = form("""
                {"playerId":15,"player":"alice","worldId":0,"type":7,"rate":1.5}
                """).grant();
        PlayerGrantService.validate(rate);
        rate.setRate(Float.POSITIVE_INFINITY);
        assertThrows(BizException.class, () -> PlayerGrantService.validate(rate));
    }

    @Test void mvcPrincipalAndJsonConverterRoundTripEquipmentToTheSameOwner() throws Exception {
        var mapper = mock(PlayerGrantMapper.class);
        var tx = mock(PlatformTransactionManager.class);
        var give = mock(GiveService.class);
        var stored = new AtomicReference<PlayerGrantMapper.Row>();
        when(tx.getTransaction(any())).thenAnswer(i -> new SimpleTransactionStatus());
        when(mapper.lockOwner(25)).thenReturn(25);
        when(mapper.find(25, ID)).thenAnswer(i -> stored.get());
        when(mapper.reserve(eq(25), eq(ID), eq(""), anyString())).thenAnswer(i -> {
            stored.set(new PlayerGrantMapper.Row(ID, "", i.getArgument(3), "PROCESSING"));
            return 1;
        });
        when(mapper.finish(25, ID, "ACCEPTED", null)).thenAnswer(i -> {
            stored.set(new PlayerGrantMapper.Row(ID, "", stored.get().payload(), "ACCEPTED"));
            return 1;
        });
        var controller = new PlayerGrantController(new PlayerGrantService(mapper, give, tx));
        var submit = PlayerGrantController.class.getMethod("submit", UserDetailsImpl.class, byte[].class);
        var principal = new UserDetailsImpl(25, "admin", "", List.of());
        var original = SecurityContextHolder.getContext();
        try {
            var context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(new UsernamePasswordAuthenticationToken(principal, null, List.of()));
            SecurityContextHolder.setContext(context);
            var resolver = new AuthenticationPrincipalArgumentResolver();
            var admin = (UserDetailsImpl) resolver.resolveArgument(new MethodParameter(submit, 0),
                    null, mock(NativeWebRequest.class), null);
            assertSame(principal, admin);
            var headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            var input = mock(HttpInputMessage.class);
            when(input.getHeaders()).thenReturn(headers);
            when(input.getBody()).thenReturn(new ByteArrayInputStream(body(GEAR)));
            var converter = new ByteArrayHttpMessageConverter();
            assertTrue(converter.canRead(byte[].class, headers.getContentType()));
            var json = new ObjectMapper();
            var empty = json.readTree(json.writeValueAsBytes(controller.latest(admin)));
            assertTrue(empty.has("data") && empty.get("data").isNull());
            var result = controller.submit(admin, converter.read(byte[].class, input));
            var output = json.readTree(json.writeValueAsBytes(result));
            assertEquals(20000, output.path("code").intValue());
            assertEquals(ID, output.path("responseId").asText());
            assertEquals("ACCEPTED", output.at("/data/state").asText());
            assertEquals(json.readTree(GEAR), output.at("/data/grant"));
            verify(give).give(any());
        } finally {
            SecurityContextHolder.setContext(original);
        }
    }
}
