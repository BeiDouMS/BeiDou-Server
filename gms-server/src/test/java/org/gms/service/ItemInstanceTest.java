package org.gms.service;

import org.gms.client.inventory.Equip;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.Item;
import org.gms.server.ItemInformationProvider;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@org.junit.jupiter.api.extension.ExtendWith(org.gms.support.OfflineGameContext.class)
class ItemInstanceTest {
    @Test void templateCopiesMintFreshInstancesButHandOffSnapshotsPreserveTheOriginal() {
        try (var provider = mockStatic(ItemInformationProvider.class)) {
            var info = mock(ItemInformationProvider.class);
            provider.when(ItemInformationProvider::getInstance).thenReturn(info);
            var source = new Equip(1302000, (short) 1);
            long id = source.getEquipmentInstanceId();
            assertTrue(id >= (1L << 62));
            Item copy = source.copy();
            assertNotEquals(id, copy.getEquipmentInstanceId());
            assertNotEquals(copy.getEquipmentInstanceId(), source.copy().getEquipmentInstanceId());
            Item received = InventoryTransfer.copy(source);
            assertNotNull(received);
            assertEquals(id, received.getEquipmentInstanceId());
            assertEquals(0, new Item(2000000, (short) 1, (short) 1).getEquipmentInstanceId());
        }
    }
}
