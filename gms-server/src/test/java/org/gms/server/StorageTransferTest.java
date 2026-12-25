package org.gms.server;

import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.dao.BorrowedMapper;
import org.gms.service.ItemContainerVersion;
import org.gms.dao.mapper.ItemStoreMapper;
import org.gms.service.persistence.StorageDataService;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@org.junit.jupiter.api.extension.ExtendWith(org.gms.support.OfflineGameContext.class)
class StorageTransferTest {
    private static Storage empty(long coins) throws ReflectiveOperationException {
        Constructor<Storage> ctor = Storage.class.getDeclaredConstructor(int.class, byte.class, long.class);
        ctor.setAccessible(true);
        return ctor.newInstance(10, (byte) 4, coins);
    }

    @Test
    void depositAndWithdrawalRespectTheLongBoundary() throws Exception {
        Storage vault = empty(100);
        assertFalse(vault.moveMeso(101));
        assertFalse(vault.moveMeso(Long.MIN_VALUE));
        assertFalse(vault.moveMeso(-Long.MAX_VALUE));
        assertEquals(100, vault.getMeso());
        assertTrue(vault.moveMeso(-3_000_000_000L));
        assertEquals(3_000_000_100L, vault.getMeso());
        assertTrue(vault.moveMeso(3_000_000_100L));
        assertEquals(0, vault.getMeso());
    }

    @Test
    void sortingDoesNotMutateLiveItemsOrAcceptLostPets() {
        Item original = new Item(2000000, (short) 1, (short) 7);
        Item copy = Storage.copyItems(List.of(original)).getFirst();
        copy.setQuantity((short) 8);
        copy.setPosition((short) 2);
        assertEquals(7, original.getQuantity());
        assertEquals(1, original.getPosition());
        Item lost = new Item(5000000, (short) 1, (short) 1) {
            @Override
            public int getPetId() { return 42; }
        };
        assertNull(Storage.copyItems(List.of(lost)));
    }

    @Test
    void arrangeKeepsExpiryFlagAndGiftBoundaries() {
        Item a = new Item(2000000, (short) 1, (short) 1);
        Item b = new Item(2000000, (short) 2, (short) 1);
        assertTrue(StorageInventory.sameStack(a, b));
        b.setGiftFrom("gift");
        assertFalse(StorageInventory.sameStack(a, b));
        a.setGiftFrom("gift");
        a.setExpiration(12345);
        assertFalse(StorageInventory.sameStack(a, b));
        Item flagged = new Item(2000000, (short) 3, (short) 1) {
            @Override
            public short getFlag() { return 1; }
        };
        b.setGiftFrom("");
        assertFalse(StorageInventory.sameStack(b, flagged));
    }

    @Test
    void staleOrWrongCategorySlotsCannotSelectOtherItems() throws Exception {
        Storage vault = empty(0);
        Item item = new Item(2000000, (short) 1, (short) 1);
        assertTrue(vault.store(item));
        assertNull(vault.selectedItem(InventoryType.ETC, 0));
        assertNull(vault.selectedItem(InventoryType.USE, -1));
        assertNull(vault.selectedItem(InventoryType.USE, 1));
        assertSame(item, vault.selectedItem(InventoryType.USE, 0));
        vault.close();
        assertNull(vault.selectedItem(InventoryType.USE, 0));
        assertFalse(vault.whileOpen(() -> vault.moveMeso(-99)));
        assertEquals(0, vault.getMeso());
        assertEquals(List.of(item), vault.getItems());
    }

    @Test
    void failureAfterHeaderUpdatePropagatesToCharacterTransaction() throws Exception {
        Connection con = mock(Connection.class);
        var header = mock(StorageDataService.class);
        when(con.getAutoCommit()).thenReturn(false);
        when(header.saveToDBUpdateStorages(4, 0L, 10)).thenReturn(1);
        Storage vault = empty(0);
        SQLException failed = new SQLException("storage items");
        try (var source = mockStatic(StorageDataService.class);
             var items = mockStatic(BorrowedMapper.class)) {
            source.when(() -> StorageDataService.using(con)).thenReturn(header);
            items.when(() -> BorrowedMapper.call(same(con), eq(ItemStoreMapper.class), any())).thenThrow(failed);
            assertSame(failed, assertThrows(SQLException.class, () -> vault.saveToDB(con, new ItemContainerVersion.Batch())));
            verify(header).saveToDBUpdateStorages(4, 0L, 10);
            items.verify(() -> BorrowedMapper.call(same(con), eq(ItemStoreMapper.class), any()));
        }
        verify(con, never()).commit();
        verify(con, never()).rollback();
    }
}
