package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.inventory.Pet;
import org.gms.server.maps.Foothold;
import org.gms.server.maps.FootholdTree;
import org.gms.server.maps.MapleMap;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;

import java.awt.Point;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class PetSpawnPositionTest {
    @Test
    void projectionKeepsNormalGroundButStartsAtTheOwnerAboveADeepDrop() {
        var map = mock(MapleMap.class);
        var tree = mock(FootholdTree.class);
        var owner = mock(Character.class);
        var origin = new Point(15, -700);
        doCallRealMethod().when(map).setFootholds(tree);
        map.setFootholds(tree);
        doCallRealMethod().when(map).positionPet(any(), eq(origin));

        for (int height : new int[]{0, 600, 601, 1800}) {
            var pet = mock(Pet.class);
            int y = origin.y + height;
            var foothold = new Foothold(new Point(0, y), new Point(40, y), 31);
            when(tree.findBelow(any())).thenReturn(foothold);
            map.positionPet(pet, origin);
            var spawn = ArgumentCaptor.forClass(Point.class);
            verify(pet).setPos(spawn.capture());
            assertNotSame(origin, spawn.getValue());
            assertEquals(height > 600 ? origin : new Point(15, y - 1), spawn.getValue());
            verify(pet).setFh(height > 600 ? 0 : 31);
            assertTrue(MovePetHandler.canFollow(owner, spawn.getValue(), origin));
        }
        assertEquals(new Point(15, -700), origin);
        assertFalse(MovePetHandler.canFollow(owner, origin, new Point(15, -99)));
    }
}
