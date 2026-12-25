package org.gms.controller;

import org.gms.config.I18nConfig;
import org.gms.dao.mapper.PartyQuestMapper;
import org.gms.exception.BizException;
import org.gms.manager.ServerManager;
import org.gms.property.ServiceProperty;
import org.gms.service.PartyQuestService;
import org.gms.util.I18nUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.context.MessageSource;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminPartyQuestTest {
    private static final String ID = "12345678-1234-4123-8123-123456789abc";
    private static final String VALID = """
            {"requestId":"%s","data":{"chainKey":"AmoriaPQ","dailyLimit":0,"enabled":false}}
            """.formatted(ID).strip();
    private final PartyQuestMapper mapper = mock(PartyQuestMapper.class);
    private final PartyQuestController controller = new PartyQuestController(new PartyQuestService(mapper));

    @BeforeAll static void messages() {
        var ctx = mock(ApplicationContext.class);
        var settings = new ServiceProperty();
        settings.setLanguage("zh-CN");
        var config = new I18nConfig();
        when(ctx.getBean(ServiceProperty.class)).thenReturn(settings);
        when(ctx.getBean("messageSource", MessageSource.class)).thenReturn(config.messageSource());
        when(ctx.getBean("logSource", MessageSource.class)).thenReturn(config.logSource());
        when(ctx.getBean("exceptionSource", MessageSource.class)).thenReturn(config.exceptionSource());
        try (var manager = mockStatic(ServerManager.class)) {
            manager.when(ServerManager::getApplicationContext).thenReturn(ctx);
            I18nUtil.getExceptionMessage("ILLEGAL_PARAMETERS");
        }
    }

    @BeforeEach void login() {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("staff", null, "ROLE_ADMIN"));
    }

    @AfterEach void logout() {
        SecurityContextHolder.clearContext();
    }

    private static byte[] bytes(String body) {
        return body.getBytes(StandardCharsets.UTF_8);
    }

    @Test void explicitZeroAndFalseRemainValidWithoutALegacyRemark() {
        when(mapper.logConfig(anyString(), anyString(), anyString())).thenReturn(1);
        var result = controller.setConfig(bytes(VALID));
        assertEquals(20000, result.getCode());
        assertEquals(ID, result.getResponseId());
        assertTrue(result.getData());
        verify(mapper).save("AmoriaPQ", "爱情迷宫", 0, false, "");
        verify(mapper).logConfig("staff", "AmoriaPQ", "limit=0, enabled=false");
    }

    @Test void acceptsTheUpperBoundAndUnicodeRemarks() {
        when(mapper.logConfig(anyString(), anyString(), anyString())).thenReturn(1);
        String remark = "副本".repeat(128);
        var result = controller.setConfig(bytes(VALID.replace(":0,", ":99,")
                .replace("false", "true,\"remark\":\"" + remark + "\"")));
        assertTrue(result.getData());
        verify(mapper).save("AmoriaPQ", "爱情迷宫", 99, true, remark);
        verify(mapper).logConfig("staff", "AmoriaPQ", "limit=99, enabled=true");
    }

    @Test void malformedValuesAreNeverTreatedAsDisabledOrUnlimited() {
        for (String body : List.of(
                "", "null", VALID + "{}", VALID.replace(ID, "invalid"),
                VALID.replace("AmoriaPQ", "unknown"),
                VALID.replace("\"dailyLimit\":0,", ""), VALID.replace(",\"enabled\":false", ""),
                VALID.replace(":0,", ":-1,"), VALID.replace(":0,", ":100,"),
                VALID.replace(":0,", ":4294967296,"), VALID.replace(":0,", ":1.5,"),
                VALID.replace(":0,", ":\"0\","), VALID.replace(":0,", ":null,"),
                VALID.replace("false", "null"), VALID.replace("false", "\"false\""),
                VALID.replace("false", "0"), VALID.replace("false", "true,\"enabled\":false"),
                VALID.replace("false", "true,\"operator\":\"other\""),
                VALID.replace("false", "true,\"remark\":42"),
                VALID.replace("false", "true,\"remark\":\"" + "x".repeat(257) + "\""))) {
            var error = assertThrows(BizException.class, () -> controller.setConfig(bytes(body)), body);
            assertEquals(40002, error.getErrorCode());
        }
        verifyNoInteractions(mapper);
    }

    @Test void aRejectedSaveCannotProduceASuccessAuditCode() {
        var service = mock(PartyQuestService.class);
        when(service.setConfig("AmoriaPQ", 0, false, "staff", null)).thenReturn(false);
        var target = new PartyQuestController(service);
        var error = assertThrows(BizException.class, () -> target.setConfig(bytes(VALID)));
        assertEquals(40002, error.getErrorCode());
        verify(service).setConfig("AmoriaPQ", 0, false, "staff", null);
    }

    @Test void missingAuditOrActorCannotBeAcknowledged() {
        assertThrows(IllegalStateException.class, () -> controller.setConfig(bytes(VALID)));
        verify(mapper).logConfig("staff", "AmoriaPQ", "limit=0, enabled=false");
        clearInvocations(mapper);
        SecurityContextHolder.clearContext();
        assertThrows(BizException.class, () -> controller.setConfig(bytes(VALID)));
        verifyNoInteractions(mapper);
    }
}
