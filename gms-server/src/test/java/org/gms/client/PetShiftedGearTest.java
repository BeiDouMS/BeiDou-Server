package org.gms.client;

import org.gms.client.inventory.Pet;
import org.gms.net.packet.Packet;
import org.gms.server.maps.MapleMap;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class PetShiftedGearTest {
    @Test
    void replacingLeaderAndRemovingItRefreshAppearanceAtTheNewIndex() {
        var owner = mock(Character.class);
        var map = mock(MapleMap.class);
        var pet = mock(Pet.class);
        var leader = mock(Pet.class);
        when(owner.getMap()).thenReturn(map);
        when(pet.getName()).thenReturn("Alpha");
        when(pet.getItemId()).thenReturn(5000000);
        when(pet.getUniqueId()).thenReturn(41);
        when(pet.getPos()).thenReturn(new java.awt.Point(15, 30));
        when(pet.isSummoned()).thenReturn(true);
        when(owner.hasPetNameTag((byte) 0)).thenReturn(true);
        when(owner.hasPetChatballoon((byte) 1)).thenReturn(true);
        doCallRealMethod().when(owner).refreshShiftedPetGear(anyInt(), anyBoolean());

        when(owner.getPets()).thenReturn(new Pet[]{leader, pet, null});
        when(owner.getPetIndex(pet)).thenReturn((byte) 1);
        owner.refreshShiftedPetGear(1, true);
        when(owner.getPets()).thenReturn(new Pet[]{pet, null, null});
        when(owner.getPetIndex(pet)).thenReturn((byte) 0);
        owner.refreshShiftedPetGear(0, false);

        var sent = ArgumentCaptor.forClass(Packet.class);
        verify(map, times(2)).broadcastMessage(eq(owner), sent.capture(), eq(true));
        byte[] right = sent.getAllValues().get(0).getBytes();
        byte[] left = sent.getAllValues().get(1).getBytes();
        assertEquals(1, right[6]);
        assertEquals(0, right[right.length - 2]);
        assertEquals(1, right[right.length - 1]);
        assertEquals(0, left[6]);
        assertEquals(1, left[left.length - 2]);
        assertEquals(0, left[left.length - 1]);
    }
}
