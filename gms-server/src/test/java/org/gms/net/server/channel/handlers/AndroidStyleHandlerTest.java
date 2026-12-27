package org.gms.net.server.channel.handlers;

import io.netty.buffer.Unpooled;
import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.AndroidPair;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.net.opcodes.RecvOpcode;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.net.packet.InPacket;
import org.gms.net.packet.Packet;
import org.gms.server.ItemInformationProvider;
import org.gms.server.maps.MapleMap;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class AndroidStyleHandlerTest {
    private final AndroidStyleHandler handler = new AndroidStyleHandler();
    private final Client client = mock(Client.class);
    private final MapleMap map = mock(MapleMap.class);
    private Character owner;
    private Inventory worn;
    private Equip robot;
    private MockedStatic<ItemInformationProvider> items;

    @BeforeEach
    void setUp() throws Exception {
        var provider = mock(ItemInformationProvider.class);
        items = mockStatic(ItemInformationProvider.class);
        items.when(ItemInformationProvider::getInstance).thenReturn(provider);
        var ctor = Character.class.getDeclaredConstructor();
        ctor.setAccessible(true);
        owner = spy(ctor.newInstance());
        doReturn(75).when(owner).getId();
        doReturn(client).when(owner).getClient();
        doReturn(map).when(owner).getMap();
        doReturn(false).when(owner).isChangingMaps();
        doReturn(false).when(owner).isAwayFromWorld();
        doNothing().when(owner).sendPacket(any());
        when(client.getPlayer()).thenReturn(owner);
        worn = owner.getInventory(InventoryType.EQUIPPED);
        robot = new Equip(1662000, (short) -1200);
        worn.addItemFromDB(robot);
        worn.addItemFromDB(new Equip(1672000, (short) -61));
    }

    @AfterEach
    void tearDown() {
        items.close();
    }

    private InPacket request(int version, long key, int before, int after, int size) {
        var buf = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN);
        buf.put((byte) version).putInt(1662000).putLong(key).putInt(before).putInt(after);
        return new ByteBufInPacket(Unpooled.wrappedBuffer(buf.array(), 0, size));
    }

    @Test
    void malformedOrDetachedRequestsCauseNoMutationOrPeerBroadcast() {
        assertEquals(0x37AE, RecvOpcode.ANDROID_STYLE.getValue());
        long key = robot.getEquipmentInstanceId();
        for (int size : new int[] {0, 1, 20, 22}) handler.handlePacket(request(1, key, 0, 1, size), client);
        handler.handlePacket(request(2, key, 0, 1, 21), client);
        doReturn(true).when(owner).isChangingMaps();
        handler.handlePacket(request(1, key, 0, 1, 21), client);
        doReturn(false).when(owner).isChangingMaps();
        doReturn(mock(Client.class)).when(owner).getClient();
        handler.handlePacket(request(1, key, 0, 1, 21), client);
        assertEquals(0, robot.getAndroidAppearance());
        verify(map, never()).broadcastPetUpdate(any(), anyList());
    }

    @Test
    void sameTemplateSwitchAndCustomizationPublishDistinctSnapshotsButStalePanelOnlyResyncsSelf() {
        long key = robot.getEquipmentInstanceId();
        owner.sendAndroidAppearance();
        verify(owner).sendPacket(any());
        handler.handlePacket(request(1, key, 0, 1, 21), client);
        var first = AndroidPair.read(owner);
        assertEquals(1, first.packed());
        handler.handlePacket(request(1, key, 0, 0x101, 21), client);
        var stale = ArgumentCaptor.forClass(Packet.class);
        verify(client).sendPacket(stale.capture());
        assertArrayEquals(first.appearance(75).getBytes(), stale.getValue().getBytes());

        worn.removeSlot((short) -1200);
        var replacement = new Equip(1662000, (short) -1200);
        worn.addItemFromDB(replacement);
        // 校正旧面板时刚好已换上新机体，随后给同图观察者的广播仍然不能丢。
        handler.handlePacket(request(1, key, 1, 0, 21), client);
        owner.refreshAndroidHeartState();
        owner.refreshAndroidHeartState();
        var second = AndroidPair.read(owner);
        assertNotEquals(key, second.key());
        assertEquals(0, second.packed());
        handler.handlePacket(request(1, key, 0, 1, 21), client);
        assertEquals(0, replacement.getAndroidAppearance());
        worn.removeSlot((short) -61);
        owner.refreshAndroidHeartState();
        ArgumentCaptor<List<Packet>> updates = ArgumentCaptor.captor();
        verify(map, times(3)).broadcastPetUpdate(eq(owner), updates.capture());
        var sent = updates.getAllValues();
        assertArrayEquals(first.appearance(75).getBytes(), sent.get(0).getFirst().getBytes());
        assertArrayEquals(second.appearance(75).getBytes(), sent.get(1).getFirst().getBytes());
        assertArrayEquals(AndroidPair.read(owner).appearance(75).getBytes(), sent.get(2).getFirst().getBytes());
    }
}
