package org.gms.util;

import org.gms.client.inventory.Equip;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.OutPacket;
import org.gms.server.ItemInformationProvider;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AnvilWireTest {
    @Test void plainAndInvalidAppearancesRetainOldSentinel() {
        for (int value : new int[]{0, -1, 999999, 2000000, Integer.MAX_VALUE}) {
            assertEquals(-1, PacketCreator.anvilVisualWord(value));
        }
    }

    @Test void twoConsecutiveItemsChangeOnlyOneReservedWord() {
        try (var provider = mockStatic(ItemInformationProvider.class)) {
            var info = mock(ItemInformationProvider.class);
            provider.when(ItemInformationProvider::getInstance).thenReturn(info);
            var weapon = new Equip(1302000, (short) 5);
            weapon.setPotential1((short) 1234);
            var second = new Equip(1002000, (short) -1);
            var plain = OutPacket.create(SendOpcode.ENHANCE_RESULT);
            PacketCreator.addItemInfo(plain, weapon, false);
            int end = plain.getBytes().length;
            PacketCreator.addItemInfo(plain, second, false);
            var expected = plain.getBytes();
            var bytes = ByteBuffer.wrap(expected).order(ByteOrder.LITTLE_ENDIAN);
            int offset = end - 79 - Integer.BYTES;
            assertEquals(-1, bytes.getInt(offset));
            assertEquals(1234, bytes.getShort(offset + Integer.BYTES));
            weapon.setAnvilItemId(1302001);
            var skinned = OutPacket.create(SendOpcode.ENHANCE_RESULT);
            PacketCreator.addItemInfo(skinned, weapon, false);
            PacketCreator.addItemInfo(skinned, second, false);
            bytes.putInt(offset, 0x58000000 | 1302001);
            assertArrayEquals(expected, skinned.getBytes());
        }
    }
}
