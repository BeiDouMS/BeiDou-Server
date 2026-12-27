package org.gms.service;

import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.ItemFactory;
import org.gms.dao.entity.ItemStoreRow;
import org.gms.dao.mapper.ItemStoreMapper;
import org.gms.support.OfflineGameContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.sql.Connection;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineGameContext.class)
class ItemStoreIncrementalTest {
    private static final int OWNER = 18;

    private static ItemStoreRow item(long id, int quantity) {
        var row = new ItemStoreRow();
        row.setInventoryItemId(id);
        row.setItemId(2000000);
        row.setInventoryType(InventoryType.USE.getType());
        row.setQuantity(quantity);
        row.setPosition(1);
        row.setOwner("saved");
        return row;
    }

    private static ItemStoreRow equip(long id) {
        var row = item(id, 1);
        row.setInventoryType(InventoryType.EQUIP.getType());
        row.setItemId(1000000);
        row.setInstanceId(99);
        row.setStoreType(1);
        row.setStoreOwner(OWNER);
        row.setClaimKey("current");
        return row;
    }

    @Test void detachedValuesAndPhysicalIdsMustMatchEvenForOrdinaryStacks() {
        var mapper = mock(ItemStoreMapper.class);
        var live = item(7, 2);
        var image = new ItemStoreService.Image(List.of(live));
        var actual = item(7, 2);
        when(mapper.lockSnapshot(1, false, OWNER, null, false)).thenReturn(List.of(actual));
        live.setInventoryItemId(0); // 普通物品在游戏内不带物理键。
        assertTrue(image.matches(mapper, 1, false, OWNER, List.of(live), Map.of()));
        live.setOwner("changed");
        assertFalse(image.matches(mapper, 1, false, OWNER, List.of(live), Map.of()));
        live.setOwner("saved");
        actual.setInventoryItemId(8);
        assertThrows(ItemContainerVersion.Conflict.class, () -> image.matches(mapper, 1, false, OWNER, List.of(live), Map.of()));
        actual.setInventoryItemId(7);
        actual.setQuantity(3);
        assertThrows(ItemContainerVersion.Conflict.class, () -> image.matches(mapper, 1, false, OWNER, List.of(live), Map.of()));
        assertFalse(image.matches(mapper, 1, false, OWNER, List.of(), Map.of()));
        assertFalse(ItemStoreService.Image.bounded(Collections.nCopies(129, live)));
    }

    @Test void equipmentUsesTheExistingLockAndStableIdentity() {
        var mapper = mock(ItemStoreMapper.class);
        var live = equip(8);
        var actual = equip(8);
        var image = new ItemStoreService.Image(List.of(live));
        var locked = Map.of(99L, actual);
        when(mapper.lockSnapshot(1, false, OWNER, null, false)).thenReturn(List.of(actual));
        assertTrue(image.matches(mapper, 1, false, OWNER, List.of(live), locked));
        live.setAndroidAppearance(1);
        assertFalse(image.matches(mapper, 1, false, OWNER, List.of(live), locked));
        live.setAndroidAppearance(0);
        live.setLimitBreak(1L << 34);
        assertFalse(image.matches(mapper, 1, false, OWNER, List.of(live), locked));
        live.setLimitBreak(0);
        actual.setStoreOwner(OWNER + 1);
        assertThrows(ItemContainerVersion.Conflict.class, () -> image.matches(mapper, 1, false, OWNER, List.of(live), locked));
        actual.setStoreOwner(OWNER);
        actual.setClaimKey("new");
        assertThrows(ItemContainerVersion.Conflict.class, () -> image.matches(mapper, 1, false, OWNER, List.of(live), locked));
        assertThrows(ItemContainerVersion.Conflict.class,
                () -> image.matches(mapper, 1, false, OWNER, List.of(live), Map.of()));
        var rebound = equip(9);
        assertThrows(ItemContainerVersion.Conflict.class,
                () -> image.matches(mapper, 1, false, OWNER, List.of(rebound), Map.of(99L, rebound)));
        when(mapper.lockSnapshot(1, false, OWNER, null, false)).thenReturn(List.of());
        assertThrows(ItemContainerVersion.Conflict.class,
                () -> image.matches(mapper, 1, false, OWNER, List.of(live), Map.of(99L, equip(8))));
    }

    @Test void onlyMatchingCommittedVersionsSkipDmlAndFullSavesStillRewrite() throws Exception {
        var con = mock(Connection.class);
        var mapper = mock(ItemStoreMapper.class);
        var holder = new ItemContainerVersion();
        holder.loaded(ItemFactory.INVENTORY, OWNER, 3);
        when(mapper.advanceVersion(eq(1), eq(OWNER), anyLong())).thenReturn(1);
        when(mapper.lockInstances(anyList())).thenReturn(List.of(equip(8)));
        when(mapper.restoreItems(eq(1), eq(OWNER), isNull(), anyList())).thenReturn(1);
        when(mapper.bindInstances(eq(1), eq(OWNER), anyList())).thenReturn(1);
        when(mapper.insertEquipment(anyList())).thenReturn(1);
        when(mapper.lockSnapshot(1, false, OWNER, null, false)).thenReturn(List.of(equip(8)));
        for (int step = 0; step < 5; step++) {
            var batch = new ItemContainerVersion.Batch();
            // 第一次模拟回滚，第二次重试，第三次可省写，第四次周期校正，第五次非增量交易。
            if (step < 4) batch.enableIncremental(con, OWNER, step != 3);
            batch.advance(con, mapper, 1, false, OWNER, holder.snapshot());
            ItemStoreService.replaceRows(mapper, 1, false, OWNER, List.of(equip(0)), batch);
            if (step == 0) continue;
            batch.committed();
        }
        assertEquals(7, holder.revision());
        verify(mapper, times(5)).lockInstances(anyList());
        verify(mapper, times(4)).deleteItems(1, false, OWNER);
        verify(mapper, times(4)).insertEquipment(anyList());
        verify(mapper, times(4)).lockSnapshot(1, false, OWNER, null, false);
        when(mapper.advanceVersion(1, OWNER, 7L)).thenReturn(0);
        var stale = new ItemContainerVersion.Batch();
        stale.enableIncremental(con, OWNER, true);
        assertThrows(ItemContainerVersion.Conflict.class,
                () -> stale.advance(con, mapper, 1, false, OWNER, holder.snapshot()));
    }

    @Test void cashRequiresTheCharacterTransactionAndTransfersDisableReuse() {
        var con = mock(Connection.class);
        var mapper = mock(ItemStoreMapper.class);
        when(mapper.advanceVersion(anyInt(), anyInt(), anyLong())).thenReturn(1);
        var standalone = new ItemContainerVersion.Batch();
        standalone.advance(con, mapper, 7, true, 24, new ItemContainerVersion());
        assertFalse(standalone.cacheable(7, 24));
        var batch = new ItemContainerVersion.Batch();
        batch.enableIncremental(con, OWNER, true);
        batch.advance(con, mapper, 1, false, OWNER, new ItemContainerVersion());
        assertTrue(batch.cacheable(1, OWNER));
        batch.advance(con, mapper, 7, true, 24, new ItemContainerVersion());
        assertTrue(batch.cacheable(7, 24));
        batch.track(2L, new ItemContainerVersion.Link(null), new ItemContainerVersion());
        assertFalse(batch.cacheable(7, 24));
    }
}
