package org.gms.support;

import org.gms.client.Character;
import org.gms.client.inventory.InventoryType;
import org.gms.config.GameConfig;
import org.gms.config.I18nConfig;
import org.gms.service.CharacterService;
import org.gms.service.ConfigService;
import org.gms.manager.ServerManager;
import org.gms.property.ServiceProperty;
import org.gms.server.CashShop;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.context.ApplicationContext;
import org.springframework.context.MessageSource;

import java.util.function.Consumer;

import static org.mockito.Mockito.*;

/** 仅在初始化旧游戏类的当前线程提供消息源，不启动 Spring、游戏服或业务数据库。 */
public final class OfflineGameContext implements BeforeAllCallback {
    @Override
    public void beforeAll(ExtensionContext ignored) throws ClassNotFoundException {
        initialize(context -> {});
    }

    public static void initialize(Consumer<ApplicationContext> services) throws ClassNotFoundException {
        var context = mock(ApplicationContext.class);
        var settings = new ServiceProperty();
        settings.setLanguage("zh-CN");
        var settingsSource = mock(ConfigService.class);
        when(settingsSource.loadGameConfigs()).thenReturn(java.util.List.of());
        when(context.getBean(ConfigService.class)).thenReturn(settingsSource);
        // 商城构造时从角色服务读取初始心愿单，离线角色从空列表开始。
        var characters = mock(CharacterService.class);
        when(characters.getWishlistsByCharacter(anyInt())).thenReturn(java.util.List.of());
        when(context.getBean(CharacterService.class)).thenReturn(characters);
        var messages = new I18nConfig();
        when(context.getBean(ServiceProperty.class)).thenReturn(settings);
        when(context.getBean("messageSource", MessageSource.class)).thenReturn(messages.messageSource());
        when(context.getBean("logSource", MessageSource.class)).thenReturn(messages.logSource());
        when(context.getBean("exceptionSource", MessageSource.class)).thenReturn(messages.exceptionSource());
        services.accept(context);
        try (var manager = mockStatic(ServerManager.class)) {
            manager.when(ServerManager::getApplicationContext).thenReturn(context);
            Class.forName(GameConfig.class.getName());
            Class.forName(Character.class.getName());
            Class.forName(CashShop.class.getName());
            Class.forName(InventoryType.class.getName());
        }
    }
}
