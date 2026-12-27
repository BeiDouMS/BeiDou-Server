package org.gms.server.maps;

import org.gms.client.Character;
import org.gms.support.OfflineGameContext;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.awt.Point;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class PetDropOwnershipTest {
    private static Character player(int id, int party) {
        var chr = mock(Character.class);
        when(chr.getId()).thenReturn(id);
        when(chr.getPartyId()).thenReturn(party);
        return chr;
    }

    private static int advertisedType(Character viewer, MapItem drop) {
        var bytes = PacketCreator.dropItemFromMapObject(viewer, drop, null, drop.getPosition(), (byte) 2).getBytes();
        // opcode, mod, oid, meso, amount, owner, dropType
        return bytes[2 + 1 + 4 + 1 + 4 + 4] & 0xff;
    }

    @Test
    void twoSoloPlayersDoNotShareProtectedLootUntilTimeout() {
        var owner = player(101, -1);
        var other = player(102, -1);
        var drop = new MapItem(350, new Point(20, 50), owner, owner, null, (byte) 0, false);
        drop.setDropTime(System.currentTimeMillis());
        drop.lockItem();
        try {
            assertEquals(2, advertisedType(owner, drop));
            assertTrue(drop.canBePickedBy(owner));
            assertEquals(0, advertisedType(other, drop));
            assertFalse(drop.canBePickedBy(other));
            drop.setDropTime(System.currentTimeMillis() - 16000);
            assertEquals(2, advertisedType(other, drop));
            assertTrue(drop.canBePickedBy(other));
        } finally {
            drop.unlockItem();
        }
    }

    @Test
    void protectedPartyDropIsFreeForTheSamePartyOnly() {
        var owner = player(101, 9);
        var ally = player(102, 9);
        var other = player(103, 10);
        var drop = new MapItem(100, new Point(20, 50), owner, owner, null, (byte) 1, false);
        drop.setDropTime(System.currentTimeMillis());
        drop.lockItem();
        try {
            assertEquals(2, advertisedType(ally, drop));
            assertTrue(drop.canBePickedBy(ally));
            assertEquals(1, advertisedType(other, drop));
            assertFalse(drop.canBePickedBy(other));
        } finally {
            drop.unlockItem();
        }
    }
}
