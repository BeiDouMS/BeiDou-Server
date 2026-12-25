package org.gms.portal.commerce;

import org.gms.config.I18nConfig;
import org.gms.manager.ServerManager;
import org.gms.property.ServiceProperty;
import org.gms.util.I18nUtil;
import org.junit.jupiter.api.BeforeAll;
import org.mockito.MockedStatic;
import org.springframework.context.ApplicationContext;
import org.springframework.context.MessageSource;

import java.util.Locale;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** 只在 I18nUtil 首次初始化时提供真实消息源，不启动游戏或替换全局应用上下文。 */
abstract class CommerceTestContext {
    @BeforeAll
    static void initializeMessages() {
        var context = mock(ApplicationContext.class);
        var settings = new ServiceProperty();
        settings.setLanguage("zh-CN");
        var config = new I18nConfig();
        when(context.getBean(ServiceProperty.class)).thenReturn(settings);
        when(context.getBean("messageSource", MessageSource.class)).thenReturn(config.messageSource());
        when(context.getBean("logSource", MessageSource.class)).thenReturn(config.logSource());
        when(context.getBean("exceptionSource", MessageSource.class)).thenReturn(config.exceptionSource());
        try (MockedStatic<ServerManager> manager = mockStatic(ServerManager.class)) {
            manager.when(ServerManager::getApplicationContext).thenReturn(context);
            I18nUtil.getExceptionMessage(Locale.CHINA, "commerce.invalid");
        }
    }
}
