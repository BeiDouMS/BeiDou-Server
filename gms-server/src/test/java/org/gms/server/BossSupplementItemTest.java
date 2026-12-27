package org.gms.server;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.net.packet.InPacket;
import org.gms.net.server.channel.handlers.ScriptedItemHandler;
import org.gms.net.server.channel.handlers.UseItemHandler;
import org.gms.provider.Data;
import org.gms.provider.DataDirectoryEntry;
import org.gms.provider.DataFileEntry;
import org.gms.provider.DataProvider;
import org.gms.server.maps.MapItem;
import org.gms.server.maps.MapObject;
import org.gms.server.maps.MapleMap;
import org.gms.support.OfflineGameContext;
import org.gms.util.PacketCreator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedStatic;

import java.awt.Point;
import java.util.HashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class BossSupplementItemTest {
    private static final int MEDAL = 2433103;
    private static final int COIN = 4310029;
    private final ItemInformationProvider info = mock(ItemInformationProvider.class, CALLS_REAL_METHODS);
    private final Client client = mock(Client.class);
    private final Character player = mock(Character.class);
    private final Inventory use = new Inventory(null, InventoryType.USE, (short) 2);
    private final Inventory etc = new Inventory(null, InventoryType.ETC, (short) 2);
    private final DataDirectoryEntry root = mock(DataDirectoryEntry.class);

    @BeforeEach void setup() {
        // Construct only the caches exercised here. The live singleton constructor loads files and the DB.
        info.itemData = info.equipData = mock(DataProvider.class);
        when(info.itemData.getRoot()).thenReturn(root);
        when(root.getSubdirectories()).thenReturn(List.of());
        info.consumeStringData = info.etcStringData = mock(Data.class);
        info.nameDescCache = new HashMap<>();
        info.itemEffects = new HashMap<>();
        info.slotMaxCache = new HashMap<>();
        info.consumeOnPickupCache = new HashMap<>();
        info.pickupRestrictionCache = new HashMap<>();
        info.accountItemRestrictionCache = new HashMap<>();
        info.untradeableCache = new HashMap<>();
        info.dropRestrictionCache = new HashMap<>();
        info.scriptedItemCache = new HashMap<>();
        info.wholePriceCache = new HashMap<>();
        info.unitPriceCache = new HashMap<>();
        info.isQuestItemCache = new HashMap<>();
        when(client.getPlayer()).thenReturn(player);
        when(player.getClient()).thenReturn(client);
        when(player.getInventory(InventoryType.USE)).thenReturn(use);
        when(player.getInventory(InventoryType.ETC)).thenReturn(etc);
        when(player.isAlive()).thenReturn(true);
    }

    private MockedStatic<ItemInformationProvider> provider() {
        var stub = mockStatic(ItemInformationProvider.class);
        stub.when(ItemInformationProvider::getInstance).thenReturn(info);
        return stub;
    }

    @Test void exactMissingIdsHaveVerifiedLimitsAndNoRewardOrTrade() {
        assertEquals("首领怪荣誉勋章", info.getName(MEDAL));
        assertEquals("十字币", info.getName(COIN));
        assertEquals(300, info.getSlotMax(client, MEDAL));
        assertEquals(9999, info.getSlotMax(client, COIN));
        for (int id : new int[]{MEDAL, COIN}) {
            assertTrue(info.itemExists(id));
            assertTrue(info.isUntradeableRestricted(id));
            assertTrue(info.isDropRestricted(id));
            assertFalse(info.isPickupRestricted(id));
            assertFalse(info.isConsumeOnPickup(id));
            assertNull(info.getScriptedItemInfo(id));
            assertNull(info.getItemEffect(id));
            assertEquals(-1, info.getPrice(id, 1));
        }
        assertTrue(info.isStorageOnlyBossMedal(MEDAL));
        assertFalse(info.isStorageOnlyBossMedal(COIN));
        assertFalse(info.itemExists(MEDAL + 1));
        assertFalse(info.itemExists(COIN + 1));
    }

    @Test void exactFileItemAndNameWinEvenWithSamePrefix() {
        var category = mock(DataDirectoryEntry.class);
        var file = mock(DataFileEntry.class);
        var pack = mock(Data.class);
        var raw = mock(Data.class);
        var name = mock(Data.class);
        when(root.getSubdirectories()).thenReturn(List.of(category));
        when(category.getName()).thenReturn("Consume");
        when(category.getFiles()).thenReturn(List.of(file));
        when(file.getName()).thenReturn("0243.img");
        when(info.itemData.getData("Consume/0243.img")).thenReturn(pack);
        when(pack.getChildByPath("02433103")).thenReturn(raw);
        when(info.consumeStringData.getChildByPath("2433103")).thenReturn(raw);
        when(raw.getChildByPath("name")).thenReturn(name);
        when(name.getData()).thenReturn("正式名称");
        assertEquals("正式名称",info.getName(MEDAL));
        assertFalse(info.isStorageOnlyBossMedal(MEDAL));
        assertFalse(info.isUntradeableRestricted(MEDAL));
        assertFalse(info.itemExists(MEDAL + 1));
    }

    private void setPlayerField(String key, Object replacement) throws Exception {
        var field = Character.class.getDeclaredField(key);
        field.setAccessible(true);
        field.set(player, replacement == null ? mock(field.getType()) : replacement);
    }

    @Test void realPlayerPickupMovesBothDropsToTheRightBag() throws Exception {
        var field = mock(MapleMap.class);
        setPlayerField("client", client);
        setPlayerField("potionJar", null);
        when(player.getId()).thenReturn(17);
        when(player.getMap()).thenReturn(field);
        when(player.getMapId()).thenReturn(105200111);
        when(player.getPartyId()).thenReturn(-1);
        when(player.needQuestItem(anyInt(), anyInt())).thenReturn(true);
        doCallRealMethod().when(player).pickupItem(any(MapObject.class), anyInt());
        doCallRealMethod().when(player).applyConsumeOnPickup(anyInt());
        try (var source = provider(); var net = mockStatic(PacketCreator.class)) {
            for (int id : new int[]{MEDAL, COIN}) {
                short count = (short) (id == MEDAL ? 7 : 9);
                var drop = new MapItem(new Item(id,(short)0,count),new Point(),null,player,null,(byte)2,false);
                drop.setDropTime(System.currentTimeMillis() - 1000);
                player.pickupItem(drop, -1);
                verify(field).pickItemDrop(any(), same(drop));
                assertEquals(count, (id == MEDAL ? use : etc).countById(id));
            }
        }
    }

    @Test void splittingAndFullBagDoNotLoseCounts() {
        try (var source = provider(); var net = mockStatic(PacketCreator.class)) {
            for (int id : new int[]{MEDAL, COIN}) {
                var bag = id == MEDAL ? use : etc;
                short cap = info.getSlotMax(client,id);
                assertTrue(InventoryManipulator.addFromDrop(client,new Item(id,(short)0,(short)(cap-1))));
                assertTrue(InventoryManipulator.addFromDrop(client,new Item(id,(short)0,(short)3)));
                assertEquals(cap,bag.getItem((short)1).getQuantity());
                assertEquals(2,bag.getItem((short)2).getQuantity());
                assertFalse(InventoryManipulator.checkSpace(client,id,cap,""));
                assertEquals(cap+2,bag.countById(id));
            }
        }
    }

    @Test void zeroLimitRejectsNormalStacksBeforeAnyWrite() {
        try (var source = provider(); var net = mockStatic(PacketCreator.class)) {
            int id = MEDAL + 1;
            assertFalse(info.isConsumeOnPickup(id));
            assertFalse(InventoryManipulator.checkSpace(client,id,1,""));
            assertEquals(0,InventoryManipulator.checkSpaceProgressively(client,id,1,"",0,false));
            assertFalse(InventoryManipulator.addById(client,id,(short)1));
            var item = new Item(id,(short)0,(short)1);
            assertFalse(InventoryManipulator.addFromDrop(client,item));
            assertFalse(InventoryManipulator.addFromDrop(client,item,(short)2));
            assertNull(use.getItem((short)1));
            assertNull(use.getItem((short)2));
            assertEquals(1,item.getQuantity());
        }
    }

    @Test void neitherUsePathConsumesAnUnimplementedMedal() {
        try (var source = provider(); var net = mockStatic(PacketCreator.class)) {
            assertTrue(InventoryManipulator.addFromDrop(client,new Item(MEDAL,(short)0,(short)7)));
            var input = mock(InPacket.class);
            when(input.readInt()).thenReturn(0, MEDAL, 0, MEDAL);
            when(input.readShort()).thenReturn((short)1);
            new UseItemHandler().handlePacket(input,client);
            new ScriptedItemHandler().handlePacket(input,client);
            assertEquals(7,use.countById(MEDAL));
            net.verify(PacketCreator::enableActions,times(2));
        }
    }
}
