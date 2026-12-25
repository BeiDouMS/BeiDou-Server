package org.gms.net.server.channel.handlers;

import org.gms.client.inventory.Equip;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.constants.inventory.ItemConstants;
import org.gms.server.ItemInformationProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AnvilUseTest {
    private static final short SOURCE = 151, SKIN = 152, TARGET = 153;
    private final Inventory cash = new Inventory(null, InventoryType.CASH, (short) 192);
    private final Inventory gear = new Inventory(null, InventoryType.EQUIP, (short) 192);
    private final Inventory use = new Inventory(null, InventoryType.USE, (short) 1);
    private final ItemInformationProvider info = mock(ItemInformationProvider.class);
    private final Item hammer = new Item(5062400, SOURCE, (short) 2);
    private final Equip skin = equipment(1302001, SKIN);
    private final Equip target = equipment(1302002, TARGET);

    private static Equip equipment(int id, short slot) {
        // 保留 Equip 真实字段，但不通过构造器读取游戏资源。
        Equip equip = mock(Equip.class, CALLS_REAL_METHODS);
        doReturn(id).when(equip).getItemId();
        equip.setPosition(slot);
        equip.setQuantity((short) 1);
        equip.setExpiration(-1);
        return equip;
    }

    @BeforeEach
    void setup() {
        cash.addItemFromDB(hammer);
        gear.addItemFromDB(skin);
        gear.addItemFromDB(target);
        when(info.getEquipStats(anyInt())).thenReturn(Map.of("cash", 0));
        when(info.itemExists(anyInt())).thenReturn(true);
        target.setStarForce(12);
        target.setWatk((short) 127);
        target.setPotential1(40041);
    }

    private AnvilUse.Result submit() {
        return AnvilUse.settle(cash, gear, use, SOURCE, 5062400, SKIN, TARGET, 1302001, 1302002, info);
    }

    private void unchanged() {
        assertSame(hammer, cash.getItem(SOURCE));
        assertEquals(2, hammer.getQuantity());
        assertSame(skin, gear.getItem(SKIN));
        assertSame(target, gear.getItem(TARGET));
        assertEquals(0, target.getAnvilItemId());
    }

    @Test
    void transfersInheritedSkinPreservesStatsAndPaysOnlyOnce() {
        skin.setAnvilItemId(1302019);
        var result = submit();
        assertNull(result.error());
        assertSame(target, result.target());
        assertEquals(1302019, target.getAnvilItemId());
        assertEquals(1302002, target.getItemId());
        assertEquals(127, target.getWatk());
        assertEquals(12, target.getStarForce());
        assertEquals(40041, target.getPotential1());
        assertNull(gear.getItem(SKIN));
        assertEquals(1, hammer.getQuantity());
        assertEquals(1, use.countById(2028093));
        assertNotNull(submit().error());
        assertEquals(1, hammer.getQuantity());
    }

    @Test
    void fullUseBagOrUnknownGiftNeverLosesTheSkin() {
        use.addItemFromDB(new Item(2000000, (short) 1, (short) 1));
        assertNotNull(submit().error());
        unchanged();
        use.removeSlot((short) 1);
        when(info.itemExists(2028093)).thenReturn(false);
        assertNotNull(submit().error());
        unchanged();
    }

    @Test
    void staleSlotSameSlotAndInvalidInheritedSkinAreRejected() {
        assertNotNull(AnvilUse.settle(cash, gear, use, SOURCE, 5062400, SKIN, TARGET, 1302012, 1302002, info).error());
        assertNotNull(AnvilUse.settle(cash, gear, use, SOURCE, 5062400, SKIN, SKIN, 1302001, 1302001, info).error());
        skin.setAnvilItemId(1402000);
        assertNotNull(submit().error());
        unchanged();
        skin.setAnvilItemId(0);
        when(info.getEquipStats(1302002)).thenReturn(Map.of("cash", 1));
        assertNotNull(submit().error());
        unchanged();
    }

    @Test
    void lockAndExpiryRejectionsAreAtomic() {
        skin.setFlag(ItemConstants.LOCK);
        assertNotNull(submit().error());
        unchanged();
        skin.setFlag((short) 0);
        target.setExpiration(1);
        assertNotNull(submit().error());
        unchanged();
        target.setExpiration(-1);
        hammer.setExpiration(1);
        assertNotNull(submit().error());
        unchanged();
        assertEquals(0, use.countById(2028093));
    }

    @Test
    void replacingTheFunctionalItemDuringValidationCancelsBothDebits() {
        Equip replacement = equipment(1302002, TARGET);
        when(info.isPickupRestricted(2028093)).thenAnswer(call -> {
            gear.addItemAt(TARGET, replacement);
            return false;
        });
        assertNotNull(submit().error());
        assertSame(replacement, gear.getItem(TARGET));
        assertSame(skin, gear.getItem(SKIN));
        assertEquals(2, hammer.getQuantity());
        assertEquals(0, replacement.getAnvilItemId());
        assertEquals(0, use.countById(2028093));
    }

    @Test
    void genderWeaponCategoryMedalAndZeroRestrictions() {
        assertTrue(AnvilUse.compatible(5062403, 1342001, 1342002));
        assertTrue(AnvilUse.compatible(5062400, 1002002, 1002002));
        assertTrue(AnvilUse.compatible(5062402, 1142002, 1142003));
        assertFalse(AnvilUse.compatible(5062402, 1002001, 1002002));
        assertFalse(AnvilUse.compatible(5062400, 1142002, 1142003));
        assertFalse(AnvilUse.compatible(5062400, 1040001, 1041001));
        assertFalse(AnvilUse.compatible(5062400, 1040001, 1042001));
        assertFalse(AnvilUse.compatible(5062400, 1302001, 1402001));
        assertFalse(AnvilUse.compatible(5062400, 1562001, 1562002));
        assertFalse(AnvilUse.compatible(5062400, 1572001, 1572002));
        assertFalse(AnvilUse.compatible(5062405, 1302001, 1302002));
    }
}
