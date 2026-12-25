package org.gms.server;

import org.gms.client.inventory.Equip;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@org.junit.jupiter.api.extension.ExtendWith(org.gms.support.OfflineGameContext.class)
class ItemShopIdentityTest {
    @Test void repurchasingHandsBackTheOriginalInstance() {
        try (var provider = mockStatic(ItemInformationProvider.class)) {
            var info = mock(ItemInformationProvider.class);
            provider.when(ItemInformationProvider::getInstance).thenReturn(info);
            var source = new Equip(1302000, (short) 3);
            var offered = Shop.soldStack(source, (short) 1);
            var returned = Shop.soldStack(offered, (short) 1);
            assertNotSame(source, returned);
            assertEquals(source.getEquipmentInstanceId(), returned.getEquipmentInstanceId());
            assertNotEquals(source.getEquipmentInstanceId(), returned.copy().getEquipmentInstanceId());
        }
    }
}
