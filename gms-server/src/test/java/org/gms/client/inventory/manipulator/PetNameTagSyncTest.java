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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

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
    }

    @AfterEach
    void tearDown() {
        config.close();
        items.close();
    }

    private void summon(int index) {
        var pet = mock(Pet.class);
        when(pet.getName()).thenReturn("Pet" + index);
        when(owner.getPet(index)).thenReturn(pet);
    }

    private void assertUpdate(int index, boolean visible) {
        var move = ArgumentCaptor.forClass(Packet.class);
        var update = ArgumentCaptor.forClass(Packet.class);
        var order = inOrder(client, map);
        order.verify(client).sendPacket(move.capture());
        order.verify(map).broadcastMessage(eq(owner), update.capture(), eq(true));
        verifyNoMoreInteractions(map);
        assertEquals(SendOpcode.INVENTORY_OPERATION.getValue(),
                ByteBuffer.wrap(move.getValue().getBytes()).order(ByteOrder.LITTLE_ENDIAN).getShort());
        var payload = ByteBuffer.wrap(update.getValue().getBytes()).order(ByteOrder.LITTLE_ENDIAN);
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

    @ParameterizedTest
    @CsvSource({"1822000,-121,false", "1832000,-129,true"})
    void absentPetOrChatBalloonDoesNotSendNameChanges(int item, short slot, boolean active) {
        if (active) summon(0);
        worn.addItemFromDB(new Equip(item, slot));
        InventoryManipulator.unequip(client, slot, BAG_SLOT);
        assertNull(worn.getItem(slot));
        verifyNoInteractions(map);
    }
}
