package org.gms.server.life;

import org.gms.client.Client;
import org.gms.config.I18nConfig;
import org.gms.constants.string.CharsetConstants;
import org.gms.manager.ServerManager;
import org.gms.support.OfflineGameContext;
import org.gms.util.ThreadLocalUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.context.ApplicationContext;
import org.springframework.context.MessageSource;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class FormosaTalkTest {
    @Test void existingDialogueAndUnrelatedFieldsKeepTheirOriginalText() {
        assertEquals("你好！", FormosaTalk.resolve(9330003, "你好！"));
        assertEquals("Yes?", FormosaTalk.resolve(9330003, "Yes?"));
        assertEquals("Really???", FormosaTalk.resolve(9330003, "Really???"));
        assertEquals("怎么了???", FormosaTalk.resolve(9330003, "怎么了???"));
        assertEquals("안녕", FormosaTalk.resolve(1012101, "안녕"));
        assertEquals("(...)", FormosaTalk.resolve(9330003, "(...)"));
    }

    @Test void absentMessagesNeverShowKeysOrCauseErrors() {
        try (var manager = mockStatic(ServerManager.class)) {
            assertEquals("(...)", FormosaTalk.resolve(9330003, "??? ??"));
        }
    }

    @Test void everyTranslationSurvivesTheActualClientCharset() {
        var previous = ThreadLocalUtil.getCurrentClient();
        try (var manager = mockStatic(ServerManager.class)) {
            var context = mock(ApplicationContext.class);
            var client = mock(Client.class);
            manager.when(ServerManager::getApplicationContext).thenReturn(context);
            when(context.getBean("messageSource", MessageSource.class)).thenReturn(new I18nConfig().messageSource());
            ThreadLocalUtil.setCurrentClient(client);
            for (int lang : new int[]{2,3}) {
                when(client.getLanguage()).thenReturn(lang);
                for (int id : new int[]{9330003,9330004,9330005,9330006,9330008,9330016,9330017,9330019,
                        9330020,9330021,9330022,9330026,9330027,9330028,9330029,9330030,9330032,9330000}) {
                    String s = FormosaTalk.resolve(id, "안녕하세요");
                    assertFalse(s.contains("???") || s.equals("(...)") || s.contains("NightMarket.talk"));
                    assertEquals(s, FormosaTalk.resolve(id,"??? ??"));
                    var charset = CharsetConstants.getCharset(lang);
                    assertEquals(s, new String(s.getBytes(charset), charset));
                }
                assertTrue(FormosaTalk.resolve(9330003, "??? ??").contains(lang == 2 ? "footsteps" : "脚步声"));
            }
        } finally {
            if (previous == null) ThreadLocalUtil.removeCurrentClient();
            else ThreadLocalUtil.setCurrentClient(previous);
        }
    }
}
