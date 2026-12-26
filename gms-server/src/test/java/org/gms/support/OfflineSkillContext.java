package org.gms.support;

import org.gms.client.SkillFactory;
import org.gms.client.inventory.Equip;
import org.gms.provider.DataProvider;
import org.gms.provider.DataProviderFactory;
import org.gms.server.ItemInformationProvider;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

/** 单独运行技能与工坊单测时，旧类初始化也使用离线物品和技能目录。 */
public final class OfflineSkillContext implements BeforeAllCallback {
    @Override public void beforeAll(ExtensionContext context) throws ClassNotFoundException {
        new OfflineGameContext().beforeAll(context);
        try (var providers = mockStatic(DataProviderFactory.class);
             var items = mockStatic(ItemInformationProvider.class)) {
            var empty = mock(DataProvider.class);
            providers.when(() -> DataProviderFactory.getDataProvider(any())).thenReturn(empty);
            items.when(ItemInformationProvider::getInstance).thenReturn(mock(ItemInformationProvider.class));
            Class.forName(Equip.class.getName());
            Class.forName(SkillFactory.class.getName());
        }
    }
}
