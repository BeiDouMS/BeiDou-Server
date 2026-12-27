package org.gms.client.processor.action;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.Pet;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.client.keybind.KeyBinding;
import org.gms.config.GameConfig;
import org.gms.server.ItemInformationProvider;
import org.gms.server.StatEffect;
import org.gms.support.OfflineSkillContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.HashMap;

import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class PetAutopotBindingTest {
    @Test
    void requireSummonGearBindingAndMatchingRecoveryBeforeUsingPotion() {
        int potion = 2000000;
        short slot = 4;
        var client = mock(Client.class);
        var owner = mock(Character.class);
        var pet = mock(Pet.class);
        var use = mock(Inventory.class);
        var equipped = mock(Inventory.class);
        var gear = mock(Item.class);
        var bottle = mock(Item.class);
        var effect = mock(StatEffect.class);
        var info = mock(ItemInformationProvider.class);
        var keys = new HashMap<Integer, KeyBinding>();
        when(client.getPlayer()).thenReturn(owner);
        when(owner.isAlive()).thenReturn(true);
        when(owner.getPets()).thenReturn(new Pet[]{pet, null, null});
        when(owner.getInventory(InventoryType.USE)).thenReturn(use);
        when(owner.getInventory(InventoryType.EQUIPPED)).thenReturn(equipped);
        when(owner.getKeymap()).thenReturn(keys);
        when(owner.getCurrentMaxHp()).thenReturn(1000);
        when(owner.getCurrentMaxMp()).thenReturn(1000);
        when(owner.getHp()).thenReturn(990);
        when(owner.getMp()).thenReturn(100);
        when(use.getItem(slot)).thenReturn(bottle);
        when(bottle.getItemId()).thenReturn(potion);
        when(bottle.getQuantity()).thenReturn((short) 10);
        when(info.getItemEffect(potion)).thenReturn(effect);
        when(effect.getMp()).thenReturn((short) 40);
        try (var items = mockStatic(ItemInformationProvider.class);
             var settings = mockStatic(GameConfig.class);
             var inventory = mockStatic(InventoryManipulator.class)) {
            items.when(ItemInformationProvider::getInstance).thenReturn(info);
            Runnable auto = () -> PetAutopotProcessor.runAutopotAction(client, slot, potion);
            keys.put(91, new KeyBinding(7, potion));
            when(gear.getItemId()).thenReturn(1812002);
            when(equipped.getItem((short) -124)).thenReturn(gear);
            auto.run(); // 未召唤
            when(pet.isSummoned()).thenReturn(true);
            auto.run(); // HP 位置绑定了只回 MP 的药
            when(effect.getHp()).thenReturn((short) 40);
            when(owner.getHp()).thenReturn(1000);
            auto.run(); // HP 已满，不能按未绑定的 MP 触发
            when(owner.getHp()).thenReturn(990);
            keys.put(91, new KeyBinding(7, potion + 1));
            auto.run();
            keys.put(91, new KeyBinding(1, potion));
            auto.run();
            keys.put(91, new KeyBinding(2, potion));
            when(equipped.getItem((short) -124)).thenReturn(null);
            auto.run();
            inventory.verifyNoInteractions();
            verify(effect, never()).applyTo(owner);

            when(equipped.getItem((short) -124)).thenReturn(gear);
            auto.run(); // 键盘设定道具绑定
            keys.clear();
            keys.put(92, new KeyBinding(7, potion));
            auto.run(); // 只有 HP 药包
            when(gear.getItemId()).thenReturn(1812003);
            when(equipped.getItem((short) -125)).thenReturn(gear);
            auto.run(); // 装备窗口绑定
            verify(effect, times(2)).applyTo(owner);
            inventory.verify(() -> InventoryManipulator.removeFromSlot(
                    client, InventoryType.USE, slot, (short) 1, false), times(2));
        }
    }
}
