package org.gms.client.processor.npc;

import org.gms.client.Character;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryTransfer;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.ItemFactory;
import org.gms.client.inventory.manipulator.DropCapacity;
import org.gms.dao.BorrowedMapper;
import org.gms.dao.model.StoreRow;
import org.gms.service.ItemContainerVersion;
import org.gms.service.persistence.FredrickDataService;
import org.gms.util.Pair;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@org.junit.jupiter.api.extension.ExtendWith(org.gms.support.OfflineGameContext.class)
class FredrickProcessorTest {
    @Test
    void validatesChargesAndLongOverflow() {
        assertEquals(0, FredrickProcessor.checkBalance(8, -8));
        assertEquals(0x21, FredrickProcessor.checkBalance(7, -8));
        assertEquals(0x21, FredrickProcessor.checkBalance(Long.MAX_VALUE, Long.MIN_VALUE));
        assertEquals(0x1F, FredrickProcessor.checkBalance(Long.MAX_VALUE, 1));
        assertEquals(0, FredrickProcessor.checkBalance(0, 3_000_000_000L));
    }

    @Test
    void feeCannotOverflowOrSilentlyIgnoreSqlFailure() throws SQLException {
        assertEquals(Long.MAX_VALUE, FredrickProcessor.prorate(Long.MAX_VALUE, 0));
        assertEquals(Long.MIN_VALUE, FredrickProcessor.prorate(Long.MIN_VALUE, 0));
        assertEquals(0, FredrickProcessor.prorate(Long.MAX_VALUE, 100));
        assertEquals(-49, FredrickProcessor.prorate(-99, 50));
        Connection con = mock(Connection.class);
        var store = mock(FredrickDataService.class);
        SQLException failed = new SQLException("fee lookup");
        when(store.netMesoSelectFredstorage(1, false)).thenThrow(failed);
        try (var source = mockStatic(FredrickDataService.class)) {
            source.when(() -> FredrickDataService.using(con)).thenReturn(store);
            assertSame(failed, assertThrows(SQLException.class, () -> FredrickProcessor.netMeso(con, 1, 100, false)));
        }
    }

    @Test
    void projectedSlotsAreDetachedUntilCommit() {
        Inventory inv = new Inventory(null, InventoryType.USE, (short) 2);
        Item old = new Item(2000000, (short) 1, (short) 99);
        inv.addItem(old);
        InventoryTransfer changes = InventoryTransfer.receive(List.of(
                new DropCapacity.Placement(inv, (short) 1, old, old, (short) 100),
                new DropCapacity.Placement(inv, (short) 2, null, old, (short) 3)));
        List<Pair<Item, InventoryType>> saved = new ArrayList<>();
        saved.add(new Pair<>(old, InventoryType.USE));
        assertTrue(changes.project(saved));
        assertEquals(List.of(100, 3), saved.stream().map(p -> (int) p.left.getQuantity()).toList());
        assertEquals(99, old.getQuantity());
        assertNull(inv.getItem((short) 2));
        assertTrue(changes.apply(() -> true));
        assertEquals(100, old.getQuantity());
        assertEquals(3, inv.getItem((short) 2).getQuantity());
        assertFalse(changes.apply(() -> true));
    }

    @Test
    void changedRowsAbortBeforePayoutOrDeletion() throws SQLException {
        Character player = mock(Character.class);
        when(player.getId()).thenReturn(42);
        when(player.getMerchantMeso()).thenReturn(5L);
        var version = mock(ItemContainerVersion.class);
        FredrickProcessor.Claim claim = new FredrickProcessor.Claim(player, 5,
                List.of(new FredrickProcessor.Row(101, 2, -1, false)), InventoryTransfer.receive(List.of()), version);
        Connection con = mock(Connection.class);
        var store = mock(FredrickDataService.class);
        var role = new StoreRow();
        role.put("MerchantMesos", 5L);
        role.put("HasMerchant", false);
        when(store.writeSelectCharacters(42)).thenReturn(List.of(role));
        var changed = new StoreRow();
        changed.put("inventoryitemid", 101L);
        changed.put("bundles", 1);
        changed.put("quantity", 1);
        changed.put("inventorytype", 2);
        changed.put("petid", -1);
        int merchant = ItemFactory.MERCHANT.getValue();
        when(store.manifestSelectInventoryitems(merchant, 42, true)).thenReturn(List.of(changed));
        try (var source = mockStatic(FredrickDataService.class)) {
            source.when(() -> FredrickDataService.using(con)).thenReturn(store);
            assertThrows(SQLException.class, () -> claim.beforeSave(con, player));
            verify(store).writeSelectCharacters(42);
            verify(version).retire(con, ItemFactory.MERCHANT, 42);
            verify(store).manifestSelectInventoryitems(merchant, 42, true);
            verifyNoMoreInteractions(store);
        }
        verify(con, never()).commit();
        verify(player, never()).withdrawMerchantMesos();
    }

    @Test
    void equipmentIsCheckedBeforeProjectionAndCannotBeClaimedTwice() throws SQLException {
        var player = mock(Character.class);
        when(player.getId()).thenReturn(42);
        var version = mock(ItemContainerVersion.class);
        var claim = new FredrickProcessor.Claim(player, 0, List.of(new FredrickProcessor.Row(105, 1, -1, true)),
                InventoryTransfer.receive(List.of()), version);
        var con = mock(Connection.class);
        var store = mock(FredrickDataService.class);
        var role = new StoreRow();
        role.put("MerchantMesos", 0L);
        role.put("HasMerchant", false);
        when(store.writeSelectCharacters(42)).thenReturn(List.of(role));
        var gear = new StoreRow();
        gear.put("inventoryitemid", 105L);
        gear.put("bundles", 1);
        gear.put("quantity", 1);
        gear.put("inventorytype", 1);
        gear.put("petid", -1);
        int merchant = ItemFactory.MERCHANT.getValue();
        when(store.manifestSelectInventoryitems(merchant, 42, true))
                .thenReturn(List.of(gear)).thenReturn(List.of());
        try (var source = mockStatic(FredrickDataService.class); var db = mockStatic(BorrowedMapper.class)) {
            source.when(() -> FredrickDataService.using(con)).thenReturn(store);
            assertThrows(SQLException.class, () -> claim.write(con, player));
            claim.beforeSave(con, player);
            claim.write(con, player);
            assertThrows(SQLException.class, () -> claim.write(con, player));
            verify(version).retire(con, ItemFactory.MERCHANT, 42);
            verify(store, times(2)).manifestSelectInventoryitems(merchant, 42, true);
            verify(store).writeUpdateCharacters(0, 42);
        }
    }

    @Test
    void staleWalletAndOpenStoreRejectTheClaim() {
        Character player = mock(Character.class);
        when(player.getMerchantMeso()).thenReturn(15L);
        FredrickProcessor.Claim claim = new FredrickProcessor.Claim(player, 15,
                List.of(), InventoryTransfer.receive(List.of()), new ItemContainerVersion());
        assertTrue(claim.matches(player));
        when(player.hasMerchant()).thenReturn(true);
        assertFalse(claim.matches(player));
        when(player.hasMerchant()).thenReturn(false);
        when(player.getMeso()).thenReturn(7L);
        assertFalse(claim.matches(player));
    }
}
