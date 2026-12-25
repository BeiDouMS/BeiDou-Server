package org.gms.management;

import org.gms.controller.WindowCashShopController;
import org.gms.model.dto.WindowCashShopClientSyncRtnDTO;
import org.gms.model.dto.WindowCashShopIconSyncRtnDTO;
import org.gms.service.WindowCashShopService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ManagedShopSyncTest {
    @Test void usesRealServiceResultsAndSeparatePublishGrants() {
        var service = mock(WindowCashShopService.class);
        var controller = new WindowCashShopController(service);
        var scan = WindowCashShopClientSyncRtnDTO.builder().itemsUpserted(41).build();
        var icons = WindowCashShopIconSyncRtnDTO.builder().updated(6).build();
        when(service.syncFromClientData(null)).thenReturn(scan);
        when(service.syncIcons(null)).thenReturn(icons);
        assertSame(scan, controller.syncFromClientData(null).getData());
        assertSame(icons, controller.syncIcons(null).getData());
        assertEquals("game:windowcashshopsync:publish", AdminPolicy.required("POST /windowCashShop/v1/syncFromClientData"));
        assertEquals("game:windowcashshop:publish", AdminPolicy.required("POST /windowCashShop/v1/syncIcons"));
    }
}
