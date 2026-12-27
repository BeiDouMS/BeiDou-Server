package org.gms.client;

import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.constants.inventory.ItemConstants;
import org.gms.net.packet.InPacket;
import org.gms.server.ItemInformationProvider;
import org.gms.server.StatEffect;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PotionJarTest {
    private final Character chr = mock(Character.class);
    private final Inventory cash = new Inventory(null, InventoryType.CASH, (short) 192);
    private final Inventory use = new Inventory(null, InventoryType.USE, (short) 192);
    private final Item tool = new Item(5821000, (short) 180, (short) 10);
    private final Item pot = new Item(5820001, (short) 191, (short) 1);
    private final PotionJar jar = new PotionJar();

    PotionJarTest() {
        cash.addItemFromDB(tool);
        cash.addItemFromDB(pot);
        when(chr.isAlive()).thenReturn(true);
        when(chr.getInventory(InventoryType.CASH)).thenReturn(cash);
        when(chr.getInventory(InventoryType.USE)).thenReturn(use);
        when(chr.getAreaInfos()).thenReturn(new HashMap<>());
    }

    private String expand() {
        return jar.expand(chr, (short) 180, 5821000, (short) 191, 5820001);
    }

    private Map<Short, String> record(String value) {
        return new HashMap<>(Map.of(PotionJar.AREA, value));
    }

    @Test void oldSavePreservedAndNinthStepPersistsEvenWithEmptyJar() {
        assertNull(jar.save());
        assertEquals(1_000_000, jar.capacity());
        for (int i = 1; i <= 9; i++) {
            assertNull(expand());
            assertEquals((i + 1) * 1_000_000, jar.capacity());
        }
        assertNotNull(expand());
        assertEquals(1, tool.getQuantity());
        assertSame(pot, cash.getItem((short) 191));
        PotionJar reload = new PotionJar();
        reload.load(record(jar.save()));
        assertEquals(10_000_000, reload.capacity());
        assertEquals("jar1:0:0:8:9", reload.save());
    }

    @Test void cannotExpandWrongExpiredLockedOrMovedJar() {
        pot.setExpiration(1);
        assertNotNull(expand());
        pot.setExpiration(-1);
        tool.setFlag((short) ItemConstants.LOCK);
        assertNotNull(expand());
        tool.setFlag((short) 0);
        assertNotNull(jar.expand(chr, (short) 180, 5821000, (short) 191, 5820000));
        pot.setPosition((short) 190);
        assertNotNull(expand());
        assertEquals(10, tool.getQuantity());
        assertNull(jar.save());
    }

    @Test void corruptLevelLeavesOriginalRecordUntouched() {
        var map = record("jar1:100:200:2:10");
        jar.load(map);
        assertNotNull(expand());
        assertEquals(10, tool.getQuantity());
        assertNull(jar.save());
        assertEquals("jar1:100:200:2:10", map.get(PotionJar.AREA));
    }

    @Test void autofillFallsBackToInventoryAndManualOverflowConsumesNothing() {
        jar.load(record("jar1:999999:0:3"));
        try (var provider = mockStatic(ItemInformationProvider.class)) {
            var info = mock(ItemInformationProvider.class);
            var heal = mock(StatEffect.class);
            provider.when(ItemInformationProvider::getInstance).thenReturn(info);
            when(info.getItemEffect(2000000)).thenReturn(heal);
            doReturn((short) 50).when(heal).getHp();
            assertFalse(jar.autoFill(chr, 2000000, (short) 1, true));
            Item potion = new Item(2000000, (short) 1, (short) 1);
            use.addItemFromDB(potion);
            InPacket in = mock(InPacket.class);
            when(in.available()).thenReturn(8);
            when(in.readShort()).thenReturn((short) 1);
            when(in.readInt()).thenReturn(2000000);
            jar.request(chr, in, (short) 1, 0, (short) 1, (short) 0, (byte) 1);
            assertSame(potion, use.getItem((short) 1));
            assertEquals("jar1:999999:0:3", jar.save());
            assertNull(expand());
            assertTrue(jar.autoFill(chr, 2000000, (short) 1, false));
            assertEquals("jar1:1000049:0:3:1", jar.save());
        }
    }

    @Test void oldOverfullValuesSurvive() {
        jar.load(record("jar1:12000000:3400000:10"));
        assertEquals("jar1:12000000:3400000:10", jar.save());
        assertNull(expand());
        assertEquals("jar1:12000000:3400000:10:1", jar.save());
    }
}
