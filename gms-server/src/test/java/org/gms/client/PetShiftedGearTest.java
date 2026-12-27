package org.gms.client;

import org.gms.client.inventory.Pet;
import org.gms.net.packet.Packet;
import org.gms.net.opcodes.SendOpcode;
import org.gms.util.PacketCreator;
import org.gms.server.maps.MapleMap;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class PetShiftedGearTest {
    @Test
    void resummonAlwaysSendsTheCurrentBodyAndExplicitClears() {
        var owner = mock(Character.class);
        var pet = mock(Pet.class);
        when(owner.getId()).thenReturn(902);
        when(owner.getPetIndex(pet)).thenReturn((byte) 1);
        when(owner.getPetEquipItemId((byte) 1)).thenReturn(1802771, 0);
        when(pet.getName()).thenReturn("P");
        when(pet.getItemId()).thenReturn(5002197);
        when(pet.getUniqueId()).thenReturn(77);
        when(pet.isSummoned()).thenReturn(true);
        when(pet.getPos()).thenReturn(new java.awt.Point(11, 17));
        for (int body : new int[]{1802771, 0}) {
            List<Packet> frames = PacketCreator.showPetWithGear(owner, pet);
            assertEquals(2, frames.size());
            assertEquals(SendOpcode.SPAWN_PET.getValue(),
                    ByteBuffer.wrap(frames.get(0).getBytes()).order(ByteOrder.LITTLE_ENDIAN).getShort());
            assertArrayEquals(PacketCreator.showPet(owner, pet, false, false).getBytes(), frames.get(0).getBytes());
            var data = ByteBuffer.wrap(frames.get(1).getBytes()).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals(0x37AB, data.getShort());
            assertEquals(1, data.get());
            assertEquals(902, data.getInt());
            assertEquals(1, data.get());
            assertEquals(77, data.getLong());
            assertEquals(body, data.getInt());
            assertEquals(0, data.get());
            assertEquals(0, data.get());
            assertFalse(data.hasRemaining());
        }
        when(pet.isSummoned()).thenReturn(false);
        assertTrue(PacketCreator.showPetWithGear(owner, pet).isEmpty());
    }

    @Test
    void aBodyOnlyShiftDoesNotRecreateTheMovingPet() {
        var owner = mock(Character.class);
        var map = mock(MapleMap.class);
        var pet = mock(Pet.class);
        when(owner.getMap()).thenReturn(map);
        when(owner.getPets()).thenReturn(new Pet[]{pet, null, null});
        when(pet.getUniqueId()).thenReturn(51);
        when(pet.isSummoned()).thenReturn(true);
        doCallRealMethod().when(owner).refreshShiftedPetGear(anyInt(), anyBoolean());
        owner.refreshShiftedPetGear(0, false);
        ArgumentCaptor<List<Packet>> sent = ArgumentCaptor.captor();
        verify(map).broadcastPetUpdate(eq(owner), sent.capture());
        assertEquals(1, sent.getValue().size());
        assertEquals(0x37AB, ByteBuffer.wrap(sent.getValue().getFirst().getBytes()).order(ByteOrder.LITTLE_ENDIAN).getShort());
    }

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

        ArgumentCaptor<List<Packet>> sent = ArgumentCaptor.captor();
        verify(map, times(2)).broadcastPetUpdate(eq(owner), sent.capture());
        byte[] right = sent.getAllValues().get(0).get(0).getBytes();
        byte[] left = sent.getAllValues().get(1).get(0).getBytes();
        assertEquals(1, sent.getAllValues().get(0).get(1).getBytes()[7]);
        assertEquals(0, sent.getAllValues().get(1).get(1).getBytes()[7]);
        assertEquals(1, right[6]);
        assertEquals(0, right[right.length - 2]);
        assertEquals(1, right[right.length - 1]);
        assertEquals(0, left[6]);
        assertEquals(1, left[left.length - 2]);
        assertEquals(0, left[left.length - 1]);
    }
}
