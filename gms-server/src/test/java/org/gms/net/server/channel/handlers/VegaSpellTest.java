package org.gms.net.server.channel.handlers;

import io.netty.buffer.Unpooled;
import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.net.packet.ByteBufInPacket;
import org.gms.server.ItemInformationProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class VegaSpellTest {
    private static final short CASH = 7, TARGET = 150, SCROLL = 164;
    private static final int VEGA = 5610000, SWORD = 1302248, ATTACK = 2043001;
    private final Inventory cash = new Inventory(null, InventoryType.CASH, (short) 24);
    private final Inventory equips = new Inventory(null, InventoryType.EQUIP, (short) 192);
    private final Inventory use = new Inventory(null, InventoryType.USE, (short) 192);
    private final ItemInformationProvider info = mock(ItemInformationProvider.class);
    private final Equip target = new Equip(SWORD, TARGET, 0);
    private final Item spell = new Item(VEGA, CASH, (short) 1);

    @BeforeEach
    void setup() {
        target.setUpgradeSlots(1);
        equips.addItemFromDB(target);
        cash.addItemFromDB(spell);
        use.addItemFromDB(new Item(ATTACK, SCROLL, (short) 1));
        when(info.getEquipStats(ATTACK)).thenReturn(Map.of("success", 10, "PAD", 1));
        when(info.getScrollReqs(ATTACK)).thenReturn(List.of());
    }

    private UseCashItemHandler.VegaResult submit(short slot, int id, int... fields) {
        var buf = Unpooled.buffer();
        try {
            for (int field : fields) buf.writeIntLE(field);
            return UseCashItemHandler.applyVega(new ByteBufInPacket(buf), slot, id, cash, equips, use, info, false);
        } finally {
            buf.release();
        }
    }

    private UseCashItemHandler.VegaResult submit() {
        return submit(CASH, VEGA, 1, TARGET, 2, SCROLL);
    }

    @Test
    void successConsumesExactlyTheSelectedPairAndAcceptsLargeSlots() {
        cash.addItemFromDB(new Item(VEGA, (short) 1, (short) 3));
        when(info.scrollEquipWithId(target, ATTACK, false, VEGA, false)).thenAnswer(call -> {
            target.setLevel((byte) 1);
            return target;
        });
        assertEquals(Equip.ScrollResult.SUCCESS, submit().effect());
        assertNull(submit());
        assertNull(use.getItem(SCROLL));
        assertNull(cash.getItem(CASH));
        assertEquals(3, cash.getItem((short) 1).getQuantity());
        verify(info).scrollEquipWithId(target, ATTACK, false, VEGA, false);
    }

    @Test
    void missStillConsumesOneOfEachMatchedSixtyPercentMaterial() {
        int spell60 = 5610001;
        cash.addItemFromDB(new Item(spell60, CASH, (short) 2));
        use.addItemFromDB(new Item(ATTACK, SCROLL, (short) 3));
        when(info.getEquipStats(ATTACK)).thenReturn(Map.of("success", 60, "PAD", 1));
        when(info.scrollEquipWithId(target, ATTACK, false, spell60, false)).thenReturn(target);
        assertEquals(Equip.ScrollResult.FAIL, submit(CASH, spell60, 1, TARGET, 2, SCROLL).effect());
        assertEquals(1, cash.getItem(CASH).getQuantity());
        assertEquals(2, use.getItem(SCROLL).getQuantity());
    }

    @Test
    void specialMaterialsAndNonVegaCashCannotPay() {
        for (int id : new int[]{2048200, 2048300, 2048400, 2048716, 2048748, 2048753, 2049500, 2531000, 2000000}) {
            use.addItemFromDB(new Item(id, SCROLL, (short) 1));
            assertNull(submit());
            assertEquals(1, use.getItem(SCROLL).getQuantity());
        }
        cash.addItemFromDB(new Item(5610002, CASH, (short) 1));
        assertNull(submit(CASH, 5610002, 1, TARGET, 2, SCROLL));
        assertEquals(1, cash.getItem(CASH).getQuantity());
        verifyNoInteractions(info);
    }

    @Test
    void invalidPacketsNeverAliasAnotherSlot() {
        assertNull(submit(CASH, VEGA, 1, TARGET, 2));
        assertNull(submit(CASH, VEGA, 1, TARGET, 2, SCROLL, 0));
        assertNull(submit(CASH, VEGA, 2, TARGET, 1, SCROLL));
        assertNull(submit(CASH, VEGA, 1, TARGET + 65536, 2, SCROLL));
        assertNull(submit(CASH, VEGA, 1, TARGET, 2, SCROLL - 65536));
        assertNull(submit((short) 2, VEGA, 1, TARGET, 2, SCROLL));
        assertSame(spell, cash.getItem(CASH));
        assertEquals(1, use.getItem(SCROLL).getQuantity());
        verifyNoInteractions(info);
    }

    @Test
    void expiredEquipmentOrMaterialAndWrongChanceNeverRoll() {
        for (Item item : List.of(target, spell, use.getItem(SCROLL))) {
            item.setExpiration(1L);
            assertNull(submit());
            item.setExpiration(-1L);
        }
        when(info.getScrollReqs(ATTACK)).thenReturn(List.of(1302000));
        assertNull(submit());
        when(info.getScrollReqs(ATTACK)).thenReturn(List.of());
        when(info.getEquipStats(ATTACK)).thenReturn(Map.of("success", 60, "PAD", 1));
        assertNull(submit());
        verify(info, never()).scrollEquipWithId(any(), anyInt(), anyBoolean(), anyInt(), anyBoolean());
        assertEquals(1, target.getUpgradeSlots());
        assertSame(spell, cash.getItem(CASH));
        assertEquals(1, use.getItem(SCROLL).getQuantity());
    }
}
