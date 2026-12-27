package org.gms.service;

import com.fasterxml.jackson.databind.json.JsonMapper;
import org.gms.dao.mapper.SideMenuMapper;
import org.gms.exception.BizException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SideMenuServiceTest {
    private final SideMenuMapper mapper = mock(SideMenuMapper.class);
    private final SideMenuService menus = spy(new SideMenuService(mapper));

    @BeforeEach void setup() {
        doNothing().when(menus).broadcast(anyInt(),anyString());
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach void tearDown() { TransactionSynchronizationManager.clearSynchronization(); }

    private static String menu(String states) {
        return """
                {"schemaVersion":1,"revision":1,"features":[{"id":"vmatrix","enabled":false}],
                "items":[{"id":"dir","kind":"folder","title":"Daily","enabled":false},
                {"id":"item","parentId":"dir","kind":"leaf","title":"NPC","action":"NpcScript","arg":"9031000:shop"},
                {"id":"cmd","kind":"leaf","title":"Command","action":"ChatCmd","arg":"@Demo Alice","enabled":false}],
                "helperStates":%s}
                """.formatted(states);
    }

    @Test void editorStatesDoNotModifyBindingsOrHardPermissions() throws Exception {
        String states = """
                [{"id":"legacy.bestiary","state":"disabled","reason":"维护中"},
                 {"id":"boss","state":"hidden"},{"id":"event","state":"disabled"},
                 {"id":"@artisan element","state":"hidden"},{"id":"@artisan soul status","state":"disabled"},
                 {"id":"9031000:shop","state":"open"},{"id":"@demo alice","state":"open"},
                 {"id":"vmatrix","state":"open"},{"id":"legacy.notices","state":"hidden"}]
                """;
        var saved = ArgumentCaptor.forClass(String.class);
        when(mapper.initialize(eq(4L),saved.capture(),eq("test"))).thenReturn(1);
        assertEquals(4,menus.save(menu(states),"test",0L));
        var json = JsonMapper.builder().build();
        var before = json.readTree(menu(states));
        var after = json.readTree(saved.getValue());
        for (var key : new String[]{"features","items","helperStates"}) assertEquals(before.get(key),after.get(key));
        verify(menus,never()).broadcast(anyInt(),anyString());
        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        verify(menus).broadcast(4,saved.getValue());
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "false", "{}", "[1]", "[null]", "[{}]",
            "[{\"id\":\"auction\",\"state\":\"open\",\"enabled\":true}]",
            "[{\"id\":\"legacy.notices\",\"state\":\"hidden\",\"reason\":null}]",
            "[{\"id\":\"@artisan element\",\"state\":\"hidden\",\"reason\":\"line\\nbreak\"}]",
            "[{\"id\":\"AUCTION\",\"state\":\"open\"}]",
            "[{\"id\":\"legacy.unknown\",\"state\":\"open\"}]",
            "[{\"id\":\"9031000\",\"state\":\"disabled\"}]",
            "[{\"id\":\"auction\",\"state\":\"off\"}]",
            "[{\"id\":\"auction\",\"state\":\"disabled\"},{\"id\":\"auction\",\"state\":\"open\"}]"})
    void refusesUnknownDuplicateMalformedAndNonDisplayFieldsBeforeWriting(String value) {
        assertThrows(BizException.class, () -> menus.save(menu(value),"test",0L));
        verifyNoInteractions(mapper);
    }

    @Test void limitIsFortyUnicodeCodePoints() {
        String mask = "[{\"id\":\"@artisan rune\",\"state\":\"disabled\",\"reason\":\"%s\"}]";
        assertThrows(BizException.class, () -> menus.save(menu(mask.formatted("雪".repeat(41))), "test",0L));
        when(mapper.initialize(eq(4L),anyString(),eq("test"))).thenReturn(1);
        assertEquals(4,menus.save(menu(mask.formatted("雪".repeat(39)+"🎁")),"test",0L));
    }
}
