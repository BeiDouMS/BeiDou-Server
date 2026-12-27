package org.gms.server.maps;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Item;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import java.awt.Point;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class PinkBeanAltarTest {
    @Test void ordinaryHitDoesNotConsumeTheAltar() {
        MapleMap field = mock(MapleMap.class);
        when(field.getId()).thenReturn(270050100);
        var stats = mock(ReactorStats.class);
        var altar = new Reactor(stats, 2708000);
        altar.setMap(field);
        var client = mock(Client.class);
        altar.hitReactor(true, 0, (short) 0, 0, client);
        verifyNoInteractions(client, stats);
    }

    @Test void offeringRemainsVisibleButUncollectableDuringTheReactorDelay() {
        var owner = mock(Character.class);
        var client = mock(Client.class);
        var item = mock(Item.class);
        when(item.getItemId()).thenReturn(4001193);
        var normal = new MapItem(item, new Point(), owner, owner, client, (byte) 2, true);
        var offering = new MapItem(item, new Point(), owner, owner, client, (byte) 2, true);
        offering.reserveForReactor();
        assertTrue(offering.isReactorOffering());
        assertTrue(offering.visibleTo(owner));
        assertFalse(offering.isPickedUp());
        offering.lockItem();
        normal.lockItem();
        try {
            assertFalse(offering.canBePickedBy(owner));
            assertFalse(offering.canBePickedBy(mock(Character.class)));
            assertTrue(normal.canBePickedBy(owner));
        } finally {
            normal.unlockItem();
            offering.unlockItem();
        }
    }
}
