package org.gms.service;

import org.apache.ibatis.session.Configuration;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.ItemFactory;
import org.gms.dao.entity.ItemStoreRow;
import org.gms.dao.mapper.ItemStoreMapper;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@org.junit.jupiter.api.extension.ExtendWith(org.gms.support.OfflineGameContext.class)
class ItemStoreServiceTest {
    private static ItemStoreRow item(int id, InventoryType type) {
        var row = new ItemStoreRow();
        row.setItemId(id);
        row.setInventoryType(type.getType());
        row.setQuantity(1);
        row.setPetId(-1);
        row.setOwner("");
        row.setGiftFrom("");
        row.setBundles(3);
        return row;
    }

    @Test void columnsAndBindingsStayAlignedAndMerchantReadsUseOneJoin() throws Exception {
        Configuration config = new Configuration();
        config.addMapper(ItemStoreMapper.class);
        String prefix = ItemStoreMapper.class.getName() + ".";
        var params = Map.of("storeType", 6, "account", false, "ownerId", 31, "merchant", true);
        String sql = config.getMappedStatement(prefix + "load").getBoundSql(params).getSql();
        assertTrue(sql.contains("JOIN inventorymerchant"));
        assertTrue(sql.contains("i.characterid = ?"));
        assertFalse(sql.contains("i.accountid = ?"));
        assertTrue(config.getMappedStatement(prefix + "deleteItems")
                .getBoundSql(Map.of("account", true)).getSql().contains("i.accountid = ?"));
        var equipment = config.getMappedStatement(prefix + "insertEquipment");
        var row = item(100, InventoryType.EQUIP);
        row.setInventoryItemId(3112345678L);
        row.setIntelligence(21);
        row.setLimitBreak(3100000000L);
        var input = Map.of("rows", List.of(row));
        var bound = equipment.getBoundSql(input);
        int columns = bound.getSql().split("VALUES")[0].split(",").length;
        assertTrue(columns >= 61);
        assertEquals(columns - 1, bound.getParameterMappings().size()); // locked 固定为 0。
        var ps = mock(PreparedStatement.class);
        config.newParameterHandler(equipment, input, bound).setParameters(ps);
        verify(ps).setLong(1, 3112345678L);
        verify(ps).setInt(6, 21);
        verify(ps).setLong(35, 3100000000L);
        assertArrayEquals(new String[]{"rows.inventoryItemId"},
                config.getMappedStatement(prefix + "insertItems").getKeyProperties());
    }

    @Test void merchantBatchesKeepEveryBundleAndEquipmentParentAligned() {
        var mapper = mock(ItemStoreMapper.class);
        var rows = new ArrayList<ItemStoreRow>();
        for (int i = 1; i <= 65; i++) {
            rows.add(item(i, i % 2 == 1 ? InventoryType.EQUIPPED : InventoryType.USE));
        }
        when(mapper.insertInstances(eq(6), eq(42), anyList())).thenAnswer(call -> {
            List<ItemStoreRow> equipment = call.getArgument(2);
            assertTrue(equipment.stream().allMatch(row -> row.getInstanceId() > 0 && row.getClaimKey() != null));
            return equipment.size();
        });
        var generated = new AtomicLong(3000000000L);
        when(mapper.insertItems(eq(6), eq(42), isNull(), anyList())).thenAnswer(call -> {
            List<ItemStoreRow> items = call.getArgument(3);
            items.forEach(row -> row.setInventoryItemId(generated.addAndGet(3)));
            return items.size();
        });
        when(mapper.insertEquipment(anyList())).thenAnswer(call -> {
            List<ItemStoreRow> equipment = call.getArgument(0);
            for (var row : equipment) {
                assertEquals(1, row.getItemId() % 2);
                assertEquals(3000000000L + 3L * row.getItemId(), row.getInventoryItemId());
            }
            return equipment.size();
        });
        when(mapper.insertMerchant(eq(42), anyList())).thenAnswer(call -> {
            List<ItemStoreRow> items = call.getArgument(1);
            for (var row : items) {
                assertEquals(3, row.getBundles());
                assertEquals(3000000000L + 3L * row.getItemId(), row.getInventoryItemId());
            }
            return items.size();
        });
        ItemStoreService.replaceRows(mapper, ItemFactory.MERCHANT.getValue(), false, 42, rows);
        var order = inOrder(mapper);
        order.verify(mapper).deleteMerchant(42);
        order.verify(mapper).deleteItems(6, false, 42);
        verify(mapper, times(2)).insertMerchant(eq(42), anyList());
        verify(mapper, times(2)).insertEquipment(anyList());
    }

    @Test void driverMustReturnEveryKeyBeforeAnyEquipmentWrite() {
        var mapper = mock(ItemStoreMapper.class);
        var row = item(1, InventoryType.EQUIP);
        row.setInventoryItemId(123);
        when(mapper.insertItems(eq(2), isNull(), eq(42), anyList())).thenReturn(1);
        assertThrows(IllegalStateException.class, () -> ItemStoreService.replaceRows(mapper, 2, true, 42, List.of(row)));
        verify(mapper, never()).insertEquipment(anyList());
    }

    @Test void duplicateOrForeignIdentityNeverStartsReplacingItems() {
        var mapper = mock(ItemStoreMapper.class);
        var row = item(1002000, InventoryType.EQUIP);
        row.setInstanceId(ItemStoreRow.newInstanceId());
        row.setClaimKey("held");
        assertThrows(IllegalStateException.class,
                () -> ItemStoreService.replaceRows(mapper, 1, false, 42, List.of(row, row)));
        var other = item(1002000, InventoryType.EQUIP);
        other.setInstanceId(row.getInstanceId());
        other.setInventoryItemId(90);
        other.setStoreOwner(41);
        other.setStoreType(1);
        other.setClaimKey("held");
        when(mapper.lockInstances(anyList())).thenReturn(List.of(other));
        assertThrows(IllegalStateException.class,
                () -> ItemStoreService.replaceRows(mapper, 1, false, 42, List.of(row)));
        row.setClaimKey("unrelated");
        assertThrows(IllegalStateException.class,
                () -> ItemStoreService.replaceRows(mapper, 1, false, 41, List.of(row)));
        verify(mapper, never()).deleteItems(anyInt(), anyBoolean(), anyInt());
        verify(mapper, never()).deleteTransferred(anyList());
    }

    @Test void onlyAutoCommitDeadlockVictimsRetryAndOnlyTwice() throws Exception {
        for (boolean auto : List.of(false, true)) {
            for (int code : List.of(1213, 1205, 0)) {
                var connection = mock(Connection.class);
                when(connection.getAutoCommit()).thenReturn(auto);
                var failure = new SQLException("simulated", "40001", code);
                when(connection.prepareStatement(anyString())).thenThrow(failure);
                var version = new ItemContainerVersion();
                assertSame(failure, assertThrows(SQLException.class, () ->
                        ItemStoreService.load(connection, ItemFactory.INVENTORY, 41, null, version)));
                verify(connection, times(auto && code == 1213 ? 3 : 1)).prepareStatement(anyString());
                verify(connection, never()).commit();
                verify(connection, never()).rollback();
                assertEquals(0, version.revision());
            }
        }
    }

    @Test void nestedFailureLeavesTransactionOwnershipWithCaller() throws Exception {
        var connection = mock(Connection.class);
        when(connection.getAutoCommit()).thenReturn(false);
        when(connection.prepareStatement(anyString())).thenThrow(new SQLException());
        assertThrows(SQLException.class, () -> ItemStoreService.replace(connection, 1, false, 42, List.of()));
        verify(connection, never()).commit();
        verify(connection, never()).rollback();
        verify(connection, never()).setAutoCommit(anyBoolean());
        verify(connection, never()).close();
    }

    @Test void rollbackFailureNeverRestoresAutoCommitOnUncertainSnapshot() throws Exception {
        var connection = mock(Connection.class);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.prepareStatement(anyString())).thenThrow(new SQLException());
        doThrow(new SQLException()).when(connection).rollback();
        var error = assertThrows(SQLException.class, () -> ItemStoreService.replace(connection, 1, false, 42, List.of()));
        assertEquals(1, error.getSuppressed().length);
        verify(connection).setAutoCommit(false);
        verify(connection, never()).setAutoCommit(true);
        verify(connection, never()).commit();
        verify(connection, never()).close();
    }
}
