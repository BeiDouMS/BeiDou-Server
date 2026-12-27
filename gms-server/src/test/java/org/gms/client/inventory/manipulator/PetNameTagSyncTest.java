package org.gms.client.inventory.manipulator;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Pet;
import org.gms.config.GameConfig;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.Packet;
import org.gms.server.ItemInformationProvider;
import org.gms.server.maps.MapleMap;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class PetNameTagSyncTest {
    private static final short BAG_SLOT = 1;
    private static final int LABEL = 1822000;
    private final Client client = mock(Client.class);
    private final Character owner = mock(Character.class);
    private final MapleMap map = mock(MapleMap.class);
    private final ItemInformationProvider info = mock(ItemInformationProvider.class);
    private MockedStatic<ItemInformationProvider> items;
    private MockedStatic<GameConfig> config;
    private Inventory bag;
    private Inventory worn;

    @BeforeEach
    void setUp() {
        items = mockStatic(ItemInformationProvider.class);
        items.when(ItemInformationProvider::getInstance).thenReturn(info);
        config = mockStatic(GameConfig.class);
        bag = new Inventory(owner, InventoryType.EQUIP, (short) 8);
        worn = new Inventory(owner, InventoryType.EQUIPPED, (short) 0);
        when(client.getPlayer()).thenReturn(owner);
        when(owner.getId()).thenReturn(605);
        when(owner.getMap()).thenReturn(map);
        when(owner.getInventory(InventoryType.EQUIP)).thenReturn(bag);
        when(owner.getInventory(InventoryType.EQUIPPED)).thenReturn(worn);
        when(owner.hasPetNameTag(anyByte())).thenCallRealMethod();
        when(owner.hasPetChatballoon(anyByte())).thenCallRealMethod();
    }

    @AfterEach
    void tearDown() {
        config.close();
        items.close();
    }

    private void summon(int index) {
        var pet = mock(Pet.class);
        when(pet.getName()).thenReturn("Pet" + index);
        when(pet.isSummoned()).thenReturn(true);
        when(pet.getUniqueId()).thenReturn(101 + index);
        when(owner.getPet(index)).thenReturn(pet);
    }

    private void assertUpdate(int index, boolean visible) {
        var move = ArgumentCaptor.forClass(Packet.class);
        ArgumentCaptor<List<Packet>> update = ArgumentCaptor.captor();
        var order = inOrder(client, map);
        order.verify(client).sendPacket(move.capture());
        order.verify(map).broadcastPetUpdate(eq(owner), update.capture());
        verifyNoMoreInteractions(map);
        assertEquals(SendOpcode.INVENTORY_OPERATION.getValue(),
                ByteBuffer.wrap(move.getValue().getBytes()).order(ByteOrder.LITTLE_ENDIAN).getShort());
        assertEquals(2, update.getValue().size());
        var payload = ByteBuffer.wrap(update.getValue().get(0).getBytes()).order(ByteOrder.LITTLE_ENDIAN);
        assertGear(update.getValue().get(1), index, 0, visible, false);
        assertEquals(SendOpcode.PET_NAMECHANGE.getValue(), payload.getShort());
        assertEquals(owner.getId(), payload.getInt());
        assertEquals(index, payload.get());
        byte[] name = new byte[Short.toUnsignedInt(payload.getShort())];
        payload.get(name);
        assertEquals("Pet" + index, new String(name, StandardCharsets.US_ASCII));
        assertEquals(visible ? 1 : 0, payload.get());
        assertFalse(payload.hasRemaining());
    }

    @ParameterizedTest
    @CsvSource({"0,-121,false", "1,-131,false", "2,-139,false", "0,-121,true", "1,-131,true", "2,-139,true"})
    void equipAndReplaceBroadcastOnlyFinalState(int index, short slot, boolean replace) {
        summon(index);
        var previous = replace ? new Equip(LABEL, slot) : null;
        if (replace) worn.addItemFromDB(previous);
        var next = new Equip(LABEL, BAG_SLOT);
        bag.addItemFromDB(next);
        when(info.canWearEquipment(owner, next, slot)).thenReturn(true);
        InventoryManipulator.equip(client, BAG_SLOT, slot);
        assertSame(next, worn.getItem(slot));
        assertSame(previous, bag.getItem(BAG_SLOT));
        assertUpdate(index, true);
    }

    @ParameterizedTest
    @CsvSource({"0,-121", "1,-131", "2,-139"})
    void unequipHidesOnlyTheMatchingPet(int index, short slot) {
        summon(index);
        var label = new Equip(LABEL, slot);
        worn.addItemFromDB(label);
        InventoryManipulator.unequip(client, slot, BAG_SLOT);
        assertNull(worn.getItem(slot));
        assertSame(label, bag.getItem(BAG_SLOT));
        assertUpdate(index, false);
    }

    @Test
    void rejectedEquipDoesNotAnnounceANameTag() {
        summon(0);
        var label = new Equip(LABEL, BAG_SLOT);
        bag.addItemFromDB(label);
        InventoryManipulator.equip(client, BAG_SLOT, (short) -121);
        assertSame(label, bag.getItem(BAG_SLOT));
        verifyNoInteractions(map);
    }

    private void assertGear(Packet packet, int index, int body, boolean label, boolean balloon) {
        var data = ByteBuffer.wrap(packet.getBytes()).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(0x37AB, data.getShort());
        assertEquals(1, data.get());
        assertEquals(605, data.getInt());
        assertEquals(index, data.get());
        assertEquals(101 + index, data.getLong());
        assertEquals(body, data.getInt());
        assertEquals(label ? 1 : 0, data.get());
        assertEquals(balloon ? 1 : 0, data.get());
        assertFalse(data.hasRemaining());
    }

    @ParameterizedTest
    @CsvSource({"0,1802771,-114", "1,1802771,-130", "2,1802771,-138",
            "0,1832000,-129", "1,1832000,-132", "2,1832000,-140"})
    void bodyAndBalloonReplacementAndUnequipAreBroadcastAfterInventory(int index, int item, short slot) {
        summon(index);
        var next = new Equip(item, BAG_SLOT);
        var previous = new Equip(item == 1802771 ? 1802900 : item, slot);
        worn.addItemFromDB(previous);
        bag.addItemFromDB(next);
        when(info.canWearEquipment(owner, next, slot)).thenReturn(true);
        when(owner.getPetEquipItemId((byte) index)).thenAnswer(ignored ->
                item == 1802771 && worn.getItem(slot) != null ? worn.getItem(slot).getItemId() : 0);
        InventoryManipulator.equip(client, BAG_SLOT, slot);
        assertSame(next, worn.getItem(slot));
        InventoryManipulator.unequip(client, slot, (short) 2);
        assertNull(worn.getItem(slot));

        var order = inOrder(client, map);
        ArgumentCaptor<List<Packet>> frames = ArgumentCaptor.captor();
        for (int i = 0; i < 2; i++) {
            order.verify(client).sendPacket(any(Packet.class));
            order.verify(map).broadcastPetUpdate(eq(owner), frames.capture());
        }
        verifyNoMoreInteractions(map);
        assertEquals(1, frames.getAllValues().get(0).size());
        assertEquals(1, frames.getAllValues().get(1).size());
        assertGear(frames.getAllValues().get(0).getFirst(), index, item == 1802771 ? item : 0, false, item == 1832000);
        assertGear(frames.getAllValues().get(1).getFirst(), index, 0, false, false);
    }

    @ParameterizedTest
    @CsvSource({"0,1802771,-114,true", "1,1832000,-132,true", "2,1802771,-138,false", "0,1832000,-129,false"})
    void expirationAndDirectDropClearTheAppearance(int index, int item, short slot, boolean expiry) {
        summon(index);
        var current = new Equip(item, slot);
        worn.addItemFromDB(current);
        when(owner.getPosition()).thenReturn(new java.awt.Point(13, 8));
        when(info.isDropRestricted(item)).thenReturn(true);
        if (expiry) {
            InventoryManipulator.removeFromSlot(client, InventoryType.EQUIPPED, slot, (short) 1, true);
        } else {
            InventoryManipulator.drop(client, InventoryType.EQUIPPED, slot, (short) 1);
        }
        assertNull(worn.getItem(slot));
        ArgumentCaptor<List<Packet>> frames = ArgumentCaptor.captor();
        var order = inOrder(client, map);
        order.verify(client).sendPacket(any(Packet.class));
        order.verify(map).broadcastPetUpdate(eq(owner), frames.capture());
        assertGear(frames.getValue().getFirst(), index, 0, false, false);
    }

    @Test
    void expirationBeforeEnteringTheMapDoesNotSendAStandaloneUpdate() {
        summon(0);
        when(owner.getMap()).thenReturn(null);
        worn.addItemFromDB(new Equip(1802771, (short) -114));
        InventoryManipulator.removeFromSlot(client, InventoryType.EQUIPPED, (short) -114, (short) 1, true);
        assertNull(worn.getItem((short) -114));
        verifyNoInteractions(map);
    }

    @Test
    void absentPetDoesNotSendNameChanges() {
        worn.addItemFromDB(new Equip(LABEL, (short) -121));
        InventoryManipulator.unequip(client, (short) -121, BAG_SLOT);
        assertNull(worn.getItem((short) -121));
        verifyNoInteractions(map);
    }
}
