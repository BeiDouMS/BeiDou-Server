package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.config.GameConfig;
import org.gms.constants.inventory.ItemConstants;
import org.gms.server.maps.MapleMap;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.awt.Point;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CashTradeDropTest {
    private static void drop(Item source, short amount, boolean cash, boolean disappears) {
        try (var data = mockStatic(ItemInformationProvider.class);
             var config = mockStatic(GameConfig.class);
             var packets = mockStatic(PacketCreator.class)) {
            var info = mock(ItemInformationProvider.class);
            data.when(ItemInformationProvider::getInstance).thenReturn(info);
            when(info.isCash(source.getItemId())).thenReturn(cash);
            config.when(() -> GameConfig.getServerBoolean("use_enforce_unmerchable_cash")).thenReturn(false);
            var chr = mock(Character.class);
            var client = mock(Client.class);
            var map = mock(MapleMap.class);
            var type = source.getInventoryType();
            var bag = new Inventory(chr, type, (short) 5);
            bag.addItem(source);
            when(client.getPlayer()).thenReturn(chr);
            when(chr.getInventory(type)).thenReturn(bag);
            when(chr.getPosition()).thenReturn(new Point());
            when(chr.getMap()).thenReturn(map);

            short initial = source.getQuantity(), flag = source.getFlag();
            InventoryManipulator.drop(client, type, (short) 1, amount);
            if (initial == amount) {
                assertNull(bag.getItem((short) 1));
            } else {
                assertSame(source, bag.getItem((short) 1));
                assertEquals(initial - amount, source.getQuantity());
                assertEquals(flag, source.getFlag());
            }

            var dropped = ArgumentCaptor.forClass(Item.class);
            if (disappears) {
                verify(map).disappearingItemDrop(eq(chr), eq(chr), dropped.capture(), any(Point.class));
                verify(map, never()).spawnItemDrop(any(), any(), any(), any(), anyBoolean(), anyBoolean());
                assertTrue(CashTradeRules.bound(dropped.getValue()));
            } else {
                verify(map, never()).disappearingItemDrop(any(), any(), any(), any());
                verify(map).spawnItemDrop(eq(chr), eq(chr), dropped.capture(), any(Point.class), eq(true), eq(true));
            }
            assertEquals(amount, dropped.getValue().getQuantity());
            assertEquals(flag, dropped.getValue().getFlag());
        }
    }

    @Test
    void cashRoomStacksDisappearEvenWhenCashDropsAreEnabled() {
        for (short amount : new short[]{1, 3}) {
            var item = new Item(5072000, (short) 1, (short) 3);
            try (var data = mockStatic(ItemInformationProvider.class)) {
                var info = mock(ItemInformationProvider.class);
                data.when(ItemInformationProvider::getInstance).thenReturn(info);
                CashTradeRules.bind(item);
            }
            drop(item, amount, true, true);
        }
        var hat = new Equip(1002000, (short) 1);
        CashTradeRules.bind(hat);
        drop(hat, (short) 1, true, true);
    }

    @Test
    void otherItemsKeepTheirConfiguredDropBehavior() {
        drop(new Item(5072000, (short) 1, (short) 2), (short) 1, true, false);
        var ordinary = new Equip(1002000, (short) 1);
        ordinary.setFlag(ItemConstants.UNTRADEABLE);
        drop(ordinary, (short) 1, true, false);
        ordinary.setFlag((short) (ItemConstants.UNTRADEABLE | ItemConstants.MERGE_UNTRADEABLE));
        drop(ordinary, (short) 1, false, false);
    }
}
