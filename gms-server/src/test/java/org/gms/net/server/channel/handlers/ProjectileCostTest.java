package org.gms.net.server.channel.handlers;

import org.gms.client.Character;
import org.gms.client.Client;
import org.gms.client.Job;
import org.gms.client.Skill;
import org.gms.client.SkillFactory;
import org.gms.client.inventory.Inventory;
import org.gms.client.inventory.InventoryType;
import org.gms.client.inventory.Item;
import org.gms.client.inventory.manipulator.InventoryManipulator;
import org.gms.constants.id.ItemId;
import org.gms.manager.ServerManager;
import org.gms.model.pojo.SkillEntry;
import org.gms.net.opcodes.SendOpcode;
import org.gms.net.packet.Packet;
import org.gms.net.server.Server;
import org.gms.provider.Data;
import org.gms.provider.DataDirectoryEntry;
import org.gms.provider.DataProvider;
import org.gms.provider.DataProviderFactory;
import org.gms.provider.wz.DataType;
import org.gms.server.ItemInformationProvider;
import org.gms.server.StatEffect;
import org.gms.server.maps.MapleMap;
import org.gms.support.OfflineSkillContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.context.ApplicationContext;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(OfflineSkillContext.class)
class ProjectileCostTest {
    private final Character player = mock(Character.class);
    private final Client client = mock(Client.class);
    private final Inventory bag = mock(Inventory.class);

    @BeforeEach void prepare() {
        when(player.getClient()).thenReturn(client);
        when(client.getPlayer()).thenReturn(player);
        when(player.getInventory(InventoryType.USE)).thenReturn(bag);
    }

    private Item slot(int id, int slot, int count) {
        var item = mock(Item.class);
        when(item.getItemId()).thenReturn(id);
        when(item.getPosition()).thenReturn((short) slot);
        when(item.getQuantity()).thenReturn((short) count);
        when(bag.getItem((short) slot)).thenReturn(item);
        return item;
    }

    @Test void otherSlotsDoNotTriggerRechargingOrNarrowLargeCosts() {
        slot(ItemId.BALANCED_FURY, 1, 2);
        var arrow = slot(2060000, 2, 800);
        try (var items = mockStatic(InventoryManipulator.class)) {
            assertTrue(new ProjectileCost(arrow, (short) 2, (short) 510).consume(player));
            items.verify(() -> InventoryManipulator.removeFromSlot(client, InventoryType.USE, (short) 2,
                    (short) 510, false, true));
            items.verifyNoMoreInteractions();
        }
    }

    @Test void selectedFuryRechargesOnlyTheMissingQuantity() {
        var star = slot(ItemId.BALANCED_FURY, 1, 11);
        var provider = mock(ItemInformationProvider.class);
        when(provider.getSlotMax(client, ItemId.BALANCED_FURY)).thenReturn((short) 900);
        try (var items = mockStatic(InventoryManipulator.class);
             var providers = mockStatic(ItemInformationProvider.class)) {
            providers.when(ItemInformationProvider::getInstance).thenReturn(provider);
            assertTrue(new ProjectileCost(star, (short) 1, (short) 1).consume(player));
            items.verify(() -> InventoryManipulator.removeFromSlot(client, InventoryType.USE, (short) 1,
                    (short) -889, false, true));
        }
    }

    @Test void emptyReplacedOrDepletedSlotCannotBeCharged() {
        var arrow = slot(2060000, 2, 20);
        var cost = new ProjectileCost(arrow, (short) 2, (short) 20);
        assertTrue(cost.available(player));
        try (var items = mockStatic(InventoryManipulator.class)) {
            when(bag.getItem((short) 2)).thenReturn(null);
            assertFalse(cost.consume(player));
            slot(2060000, 2, 20);
            assertFalse(cost.consume(player));
            when(bag.getItem((short) 2)).thenReturn(arrow);
            when(arrow.getQuantity()).thenReturn((short) 19);
            assertFalse(cost.consume(player));
            items.verifyNoInteractions();
            verify(bag, times(3)).unlockInventory();
        }
    }

    // 使用真实角色的初始 50 HP、5 MP 和 USE 背包，费用是用于验证支付顺序的合成模板。
    private static final int ARCHER = 3141500;
    private final MapleMap map = mock(MapleMap.class);

    private Character archer() throws ClassNotFoundException {
        try (var providers = mockStatic(DataProviderFactory.class);
             var manager = mockStatic(ServerManager.class)) {
            var empty = mock(DataProvider.class);
            when(empty.getRoot()).thenReturn(mock(DataDirectoryEntry.class));
            providers.when(() -> DataProviderFactory.getDataProvider(any())).thenReturn(empty);
            manager.when(ServerManager::getApplicationContext).thenReturn(mock(ApplicationContext.class));
            Class.forName(Server.class.getName());
            var archer = spy(Character.getDefault(client));
            when(client.getPlayer()).thenReturn(archer);
            doReturn(Job.BOWMASTER).when(archer).getJob();
            doReturn(map).when(archer).getMap();
            doReturn(1).when(archer).getSkillLevel(ARCHER);
            return archer;
        }
    }

    private static StatEffect effect() {
        var common = mock(Data.class);
        Map.of("cooltime", "6", "mpCon", "2", "hpCon", "3", "bulletConsume", "2").forEach((name, value) -> {
            var child = mock(Data.class);
            when(child.getType()).thenReturn(DataType.STRING);
            when(child.getData()).thenReturn(value);
            when(common.getChildByPath(name)).thenReturn(child);
        });
        return StatEffect.loadVSkillEffectFromCommon(common, ARCHER, 1, false);
    }

    private static Item arrow(Inventory use, int position, int count) {
        var item = new Item(2060000, (short) position, (short) count);
        use.addItemFromDB(item);
        return item;
    }

    private static void fire(Character archer, Item arrow, Packet observer) {
        var effect = effect();
        var skill = new Skill(ARCHER);
        skill.addLevelEffect(effect);
        archer.getEditableSkills().put(skill, new SkillEntry((byte) 1, 1, -1));
        var attack = new AbstractDealDamageHandler.AttackInfo();
        attack.ranged = true;
        attack.skill = ARCHER;
        attack.skilllevel = 1;
        attack.allDamage = Map.of();
        attack.hexaAmmo = new ProjectileCost(arrow, (short) 1, effect.getBulletConsume());
        attack.broadcastAttack(archer, observer);
        assertTrue(attack.awaitingHexaPayment());
        try (var factory = mockStatic(SkillFactory.class); var server = mockStatic(Server.class)) {
            factory.when(() -> SkillFactory.getSkill(ARCHER)).thenReturn(skill);
            server.when(Server::getInstance).thenReturn(mock(Server.class));
            new RangedAttackHandler().applyAttack(attack, archer, 1);
        }
    }

    private void rejected(Character archer) {
        assertEquals(50, archer.getHp());
        assertEquals(5, archer.getMp());
        assertFalse(archer.skillIsCooling(ARCHER));
        verify(map, never()).broadcastMessage(eq(archer), any(Packet.class), eq(false), eq(true));
    }

    @Test void swapAtPaymentDoesNotChargeEitherStackOrStartCooldown() throws Exception {
        var archer = archer();
        var use = archer.getInventory(InventoryType.USE);
        var selected = arrow(use, 1, 10);
        var replacement = new Item(2060001, (short) 2, (short) 15);
        use.addItemFromDB(replacement);
        try (var worker = Executors.newSingleThreadExecutor()) {
            doAnswer(call -> {
                // 预检已通过，另一线程把原箭移出选中格。此时还不能持有背包锁。
                worker.submit(() -> use.move((short) 1, (short) 2, (short) 2000)).get(5, TimeUnit.SECONDS);
                return call.callRealMethod();
            }).when(archer).applyHpMpChange(anyInt(), anyInt(), anyInt(), any(BooleanSupplier.class));
            fire(archer, selected, mock(Packet.class));
        }
        assertSame(replacement, use.getItem((short) 1));
        assertSame(selected, use.getItem((short) 2));
        assertEquals(10, selected.getQuantity());
        assertEquals(15, replacement.getQuantity());
        rejected(archer);
    }

    @Test void busyInventoryRejectsWithoutWaitingOnACharacterLock() throws Exception {
        var archer = archer();
        var use = archer.getInventory(InventoryType.USE);
        var selected = arrow(use, 1, 10);
        var locked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var worker = Executors.newSingleThreadExecutor()) {
            var held = worker.submit(() -> {
                use.lockInventory();
                try {
                    locked.countDown();
                    return release.await(5, TimeUnit.SECONDS);
                } finally {
                    use.unlockInventory();
                }
            });
            try {
                assertTrue(locked.await(5, TimeUnit.SECONDS));
                fire(archer, selected, mock(Packet.class));
            } finally {
                release.countDown();
            }
            assertTrue(held.get(5, TimeUnit.SECONDS));
        }
        verify(archer).applyHpMpChange(eq(3), eq(-3), eq(-2), any(BooleanSupplier.class));
        assertEquals(10, selected.getQuantity());
        rejected(archer);
    }

    @Test void manaLostAfterPrecheckLeavesAmmunitionIntact() throws Exception {
        var archer = archer();
        var use = archer.getInventory(InventoryType.USE);
        var selected = arrow(use, 1, 2);
        doAnswer(call -> {
            assertTrue(archer.applyHpMpChange(0, 0, -4));
            return call.callRealMethod();
        }).when(archer).applyHpMpChange(anyInt(), anyInt(), anyInt(), any(BooleanSupplier.class));
        fire(archer, selected, mock(Packet.class));
        assertEquals(1, archer.getMp());
        assertEquals(50, archer.getHp());
        assertEquals(2, selected.getQuantity());
        assertSame(selected, use.getItem((short) 1));
        assertFalse(archer.skillIsCooling(ARCHER));
        verify(map, never()).broadcastMessage(eq(archer), any(Packet.class), eq(false), eq(true));
    }

    @Test void swapAfterPaymentRefreshesOnlyTheMovedStack() throws Exception {
        var archer = archer();
        var use = archer.getInventory(InventoryType.USE);
        var selected = arrow(use, 1, 10);
        var replacement = new Item(2060001, (short) 2, (short) 15);
        use.addItemFromDB(replacement);
        try (var worker = Executors.newSingleThreadExecutor()) {
            doAnswer(call -> {
                assertTrue((boolean) call.callRealMethod());
                worker.submit(() -> use.move((short) 1, (short) 2, (short) 2000)).get(5, TimeUnit.SECONDS);
                return true;
            }).when(archer).applyHpMpChange(anyInt(), anyInt(), anyInt(), any(BooleanSupplier.class));
            fire(archer, selected, mock(Packet.class));
        }
        assertSame(replacement, use.getItem((short) 1));
        assertSame(selected, use.getItem((short) 2));
        assertEquals(8, selected.getQuantity());
        assertEquals(15, replacement.getQuantity());
        assertEquals(3, archer.getMp());
        var update = ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN)
                .putShort((short) SendOpcode.INVENTORY_OPERATION.getValue()).put((byte) 0).put((byte) 1)
                .put((byte) 1).put((byte) InventoryType.USE.getType()).putShort((short) 2).putShort((short) 8);
        verify(client).sendPacket(argThat(packet -> Arrays.equals(packet.getBytes(), update.array())));
    }

    @Test void lastArrowsAndManaArePaidTogetherBeforeCooldownAndObserverPacket() throws Exception {
        var archer = archer();
        var use = archer.getInventory(InventoryType.USE);
        var selected = arrow(use, 1, 2);
        var observer = mock(Packet.class);
        doAnswer(call -> {
            assertNull(use.getItem((short) 1));
            assertEquals(47, archer.getHp());
            assertEquals(3, archer.getMp());
            assertTrue(archer.skillIsCooling(ARCHER));
            return null;
        }).when(map).broadcastMessage(archer, observer, false, true);
        fire(archer, selected, observer);
        var spare = arrow(use, 1, 20);
        fire(archer, spare, observer);
        verify(map).broadcastMessage(archer, observer, false, true);
        verify(archer).addCooldown(eq(ARCHER), anyLong(), eq(6000L));
        assertEquals(20, spare.getQuantity());
        assertEquals(3, archer.getMp());
    }
}
