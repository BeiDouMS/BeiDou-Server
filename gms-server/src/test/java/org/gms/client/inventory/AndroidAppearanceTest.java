package org.gms.client.inventory;

import org.gms.client.Character;
import org.gms.constants.inventory.ItemConstants;
import org.gms.dao.entity.ItemStoreRow;
import org.gms.server.ItemInformationProvider;
import org.gms.service.ItemStoreService;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedStatic;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.sql.Connection;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class AndroidAppearanceTest {
    private final Character owner = mock(Character.class);
    private final Inventory worn = new Inventory(owner, InventoryType.EQUIPPED, (short) 0);
    private MockedStatic<ItemInformationProvider> items;
    private static final int BODY = 1662000;
    private static final int STYLE = 0x010101;

    @BeforeEach
    void setUp() {
        var provider = mock(ItemInformationProvider.class);
        items = mockStatic(ItemInformationProvider.class);
        items.when(ItemInformationProvider::getInstance).thenReturn(provider);
        when(owner.getInventory(InventoryType.EQUIPPED)).thenReturn(worn);
    }

    @AfterEach
    void tearDown() {
        items.close();
    }

    private Equip wear(int item, int slot) {
        var equip = new Equip(item, (short) slot);
        worn.addItemFromDB(equip);
        return equip;
    }

    private static Equip restore(ItemStoreRow row) throws Exception {
        var method = ItemFactory.class.getDeclaredMethod("loadEquip", ItemStoreRow.class);
        method.setAccessible(true);
        return (Equip) method.invoke(null, row);
    }

    @Test
    void channelChangeReloadAndOwnershipTransferKeepTheStyleOnItsOriginalInstanceOnly() throws Exception {
        var body = wear(BODY, -1200);
        wear(1672000, -61);
        long key = body.getEquipmentInstanceId();
        assertTrue(key > 0);
        assertTrue(AndroidPair.change(owner, BODY, key, 0, STYLE));
        var row = ItemFactory.snapshot(body, InventoryType.EQUIPPED);
        assertEquals(STYLE, row.getAndroidAppearance());
        var loaded = restore(row);
        assertEquals(key, loaded.getEquipmentInstanceId());
        assertEquals(STYLE, loaded.getAndroidAppearance());
        assertEquals(-1200, loaded.getPosition());

        var offered = (Equip) loaded.copyForTransfer();
        assertTrue(loaded.sameTradeStats(offered));
        ItemFactory.INVENTORY.receive(offered, 901);
        var transferred = ItemFactory.snapshot(offered, InventoryType.EQUIP);
        assertEquals(key, transferred.getInstanceId());
        assertNotEquals(row.getClaimKey(), transferred.getClaimKey());
        assertEquals(STYLE, restore(transferred).getAndroidAppearance());
        offered.restoreAndroidAppearance(0);
        assertFalse(loaded.sameTradeStats(offered));
        assertEquals(STYLE, loaded.getAndroidAppearance());
        var other = new Equip(BODY, (short) -1200);
        assertNotEquals(key, other.getEquipmentInstanceId());
        assertEquals(0, other.getAndroidAppearance());
    }

    @Test
    void freshAndPreviouslySavedListingsTransferTheStyleWithTheInstance() throws Exception {
        var con = mock(Connection.class);
        var body = wear(BODY, -1200);
        body.restoreAndroidAppearance(STYLE);
        for (var market : ItemMarket.values()) {
            int code = market == ItemMarket.MTS ? 16 : 15;
            if (market == ItemMarket.MTS) ItemFactory.INVENTORY.receive(body, 42);
            var capture = org.mockito.ArgumentCaptor.forClass(ItemStoreRow.class);
            try (var service = mockStatic(ItemStoreService.class)) {
                market.hold(con, 67, 42, body);
                service.verify(() -> ItemStoreService.holdListing(eq(con), eq(code), eq(67L), eq(42), capture.capture()));
            }
            var row = capture.getValue();
            assertEquals(body.getEquipmentInstanceId(), row.getInstanceId());
            assertEquals(STYLE, row.getAndroidAppearance());
            row.setStoreType(code);
            var receipt = new Equip(BODY, (short) 1);
            market.restore(receipt, row);
            assertEquals(body.getEquipmentInstanceId(), receipt.getEquipmentInstanceId());
            assertEquals(STYLE, receipt.getAndroidAppearance());
            var legacy = new Equip(BODY, (short) 1);
            market.restore(legacy, null);
            assertEquals(0, legacy.getAndroidAppearance());
        }
    }

    @Test
    void legacyAndOutOfRangeValuesDefaultWithoutChangingTheStableKey() throws Exception {
        var body = wear(BODY, -60);
        var row = ItemFactory.snapshot(body, InventoryType.EQUIPPED);
        assertEquals(0, restore(row).getAndroidAppearance());
        for (int invalid : new int[] {0x01000000, -1, 0xFF0000, 0xFF00, 0xFF}) {
            row.setAndroidAppearance(invalid);
            var loaded = restore(row);
            assertEquals(0, loaded.getAndroidAppearance());
            assertEquals(row.getInstanceId(), loaded.getEquipmentInstanceId());
        }
        row.setItemId(1672000);
        row.setAndroidAppearance(STYLE);
        assertEquals(0, restore(row).getAndroidAppearance());
    }

    @Test
    void staleForeignAndUnsupportedRequestsNeverChangeAPoweredRobot() {
        var robot = wear(BODY, -1306);
        long key = robot.getEquipmentInstanceId();
        assertFalse(AndroidPair.change(owner, BODY, key, 0, STYLE));
        var heart = wear(1672000, -161);
        assertFalse(AndroidPair.change(owner, BODY, key + 1, 0, STYLE));
        assertFalse(AndroidPair.change(owner, BODY + 1, key, 0, STYLE));
        for (int invalid : new int[] {0, -1, 0x01000000, 0xFF0000, 0xFF00, 0xFF}) {
            assertFalse(AndroidPair.change(owner, BODY, key, 0, invalid));
        }
        assertTrue(AndroidPair.change(owner, BODY, key, 0, STYLE));
        assertFalse(AndroidPair.change(owner, BODY, key, 0, 1));
        assertEquals(STYLE, robot.getAndroidAppearance());
        assertTrue(AndroidPair.change(owner, BODY, key, STYLE, 0));
        heart.setExpiration(1L);
        assertFalse(AndroidPair.change(owner, BODY, key, 0, STYLE));
        heart.setFlag(ItemConstants.LOCK);
        assertTrue(AndroidPair.change(owner, BODY, key, 0, STYLE));
        worn.removeSlot((short) -161);
        wear(1672005, -61);
        assertFalse(AndroidPair.change(owner, BODY, key, STYLE, 0));
    }

    @Test
    void onlyOneRequestWithTheSameOldAppearanceCanWin() throws Exception {
        var robot = wear(BODY, -1200);
        wear(1672000, -61);
        long key = robot.getEquipmentInstanceId();
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> {
                start.await();
                return AndroidPair.change(owner, BODY, key, 0, 1);
            });
            var b = pool.submit(() -> {
                start.await();
                return AndroidPair.change(owner, BODY, key, 0, STYLE);
            });
            start.countDown();
            assertNotEquals(a.get(), b.get());
            assertEquals(a.get() ? 1 : STYLE, AndroidPair.read(owner).packed());
        }
    }

    @Test
    void ownerAndObserverGetTheSameWireIdentityAndAFullClearWhenPowerIsLost() {
        var body = wear(BODY, -1200);
        wear(1672000, -61);
        long key = body.getEquipmentInstanceId();
        assertTrue(AndroidPair.change(owner, BODY, key, 0, STYLE));
        for (boolean powered : new boolean[] {true, false}) {
            if (!powered) worn.removeSlot((short) -61);
            var bytes = AndroidPair.read(owner).appearance(41).getBytes();
            var packet = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals(0x37AD, packet.getShort());
            assertEquals(2, packet.get());
            assertEquals(41, packet.getInt());
            assertEquals(powered ? BODY : 0, packet.getInt());
            assertEquals(powered ? 1672000 : 0, packet.getInt());
            assertEquals(powered ? STYLE : 0, packet.getInt());
            assertEquals(powered ? key : 0L, packet.getLong());
            assertFalse(packet.hasRemaining());
        }
    }
}
